package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Base64
import com.example.MainActivity
import com.example.data.model.ExecutionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

object NativeBlenderEngine {

    private const val ENGINE_ACTIVITY_CLASS = "org.blender.blender.EngineActivity"
    private const val PROCESS_NAME_SUFFIX = ":bpy_engine"

    fun isAvailable(context: Context): Boolean {
        // 1. Must be arm64-v8a device
        val isArm64 = Build.SUPPORTED_ABIS.contains("arm64-v8a")
        if (!isArm64) return false

        // 2. Class org.blender.blender.EngineActivity must be resolvable
        return try {
            Class.forName(ENGINE_ACTIVITY_CLASS)
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun execute(
        context: Context,
        script: String,
        onProgress: (String) -> Unit = {}
    ): ExecutionResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val logs = mutableListOf<String>()

        logs.add("=== Native Blender 5.3 On-Device Engine ===")

        val workDir = File(context.filesDir, "bpy_run")
        if (!workDir.exists()) {
            workDir.mkdirs()
        }

        // 1. Clean previous run outputs
        val resultFile = File(workDir, "result.json")
        val glbFile = File(workDir, "model.glb")
        val logFile = File(workDir, "engine.log")
        resultFile.delete()
        glbFile.delete()
        logFile.delete()

        // 2. Write user_script.py
        val userScriptFile = File(workDir, "user_script.py")
        userScriptFile.writeText(script)

        // 3. Ensure engine_wrapper.py is copied from assets
        val wrapperFile = File(workDir, "engine_wrapper.py")
        try {
            context.assets.open("engine_wrapper.py").use { input ->
                wrapperFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        } catch (e: Exception) {
            val err = "Failed to copy engine_wrapper.py from assets: ${e.message}"
            logs.add("ERROR: $err")
            return@withContext ExecutionResult(
                success = false,
                executionTimeMs = System.currentTimeMillis() - startTime,
                logs = logs,
                errorMessage = err
            )
        }

        // 4. Check if first run (extracting runtime)
        val runtimeMarker = File(context.filesDir, "blender/5.3")
        val isFirstRun = !runtimeMarker.exists()
        val timeoutMs = if (isFirstRun) 300_000L else 90_000L

        if (isFirstRun) {
            onProgress("First-time engine setup, please wait (extracting runtime)...")
            logs.add("First launch detected: unpacking blender_runtime.zip (~200MB), this may take up to 2-3 minutes...")
        } else {
            onProgress("Running Blender...")
            logs.add("Launching headless Blender 5.3...")
        }

        // 5. Start EngineActivity
        try {
            val intent = Intent().setClassName(context.packageName, ENGINE_ACTIVITY_CLASS).apply {
                putExtra("SCRIPT_PATH", wrapperFile.absolutePath)
                putExtra("WORK_DIR", workDir.absolutePath)
                putExtra("OUTPUT_DIR", workDir.absolutePath)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            val err = "Failed to launch EngineActivity: ${e.message}"
            logs.add("ERROR: $err")
            return@withContext ExecutionResult(
                success = false,
                executionTimeMs = System.currentTimeMillis() - startTime,
                logs = logs,
                errorMessage = err
            )
        }

        // 6. Polling loop
        val pollIntervalMs = 500L
        var elapsed = 0L
        var lastLogLine = ""

        while (elapsed < timeoutMs) {
            delay(pollIntervalMs)
            elapsed += pollIntervalMs

            // Check if result.json exists
            if (resultFile.exists() && resultFile.length() > 0) {
                break
            }

            // Check and stream engine.log updates
            if (logFile.exists() && logFile.length() > 0) {
                try {
                    val currentLines = logFile.readLines()
                    if (currentLines.isNotEmpty()) {
                        val latest = currentLines.last().trim()
                        if (latest.isNotEmpty() && latest != lastLogLine) {
                            lastLogLine = latest
                            onProgress(latest)
                        }
                    }
                } catch (_: Exception) {}
            }

            // At 8 seconds: check if process died prematurely before creating log or result
            if (elapsed >= 8000L && !logFile.exists()) {
                val isAlive = isEngineProcessAlive(context)
                if (!isAlive && !resultFile.exists()) {
                    logs.add("ERROR: Engine process died prematurely during initialization.")
                    killEngineProcess(context)
                    bringMainActivityToFront(context)
                    return@withContext ExecutionResult(
                        success = false,
                        executionTimeMs = System.currentTimeMillis() - startTime,
                        logs = logs,
                        errorMessage = "Engine process exited unexpectedly."
                    )
                }
            }
        }

        // Always kill background process and bring MainActivity to front
        killEngineProcess(context)
        bringMainActivityToFront(context)

        val totalTimeMs = System.currentTimeMillis() - startTime

        if (!resultFile.exists()) {
            val timeoutSec = timeoutMs / 1000
            val timeoutErr = "Blender execution timed out after ${timeoutSec}s."
            logs.add("ERROR: $timeoutErr")
            if (logFile.exists()) {
                try {
                    logs.add("--- Engine Log Dump ---")
                    logs.addAll(logFile.readLines())
                } catch (_: Exception) {}
            }
            return@withContext ExecutionResult(
                success = false,
                executionTimeMs = totalTimeMs,
                logs = logs,
                errorMessage = timeoutErr
            )
        }

        // Parse result.json
        try {
            val jsonStr = resultFile.readText()
            val json = JSONObject(jsonStr)
            val success = json.optBoolean("success", false)
            val error = json.optString("error", "").ifEmpty { null }
            val stdout = json.optString("stdout", "")
            val stderr = json.optString("stderr", "")
            val vertexCount = json.optInt("vertex_count", 0)
            val faceCount = json.optInt("face_count", 0)
            val executionTimeMs = json.optLong("execution_time_ms", totalTimeMs)

            if (stdout.isNotBlank()) {
                stdout.lines().filter { it.isNotBlank() }.forEach { logs.add("[stdout] $it") }
            }
            if (stderr.isNotBlank()) {
                stderr.lines().filter { it.isNotBlank() }.forEach { logs.add("[stderr] $it") }
            }

            if (!success || error != null) {
                logs.add("ERROR: ${error ?: "Script execution failed."}")
                return@withContext ExecutionResult(
                    success = false,
                    executionTimeMs = executionTimeMs,
                    logs = logs,
                    errorMessage = error ?: "Execution failed"
                )
            }

            // Success: Read GLB file
            val glbPath = json.optString("glb_path", glbFile.absolutePath)
            val finalGlbFile = File(glbPath)
            if (!finalGlbFile.exists() || finalGlbFile.length() == 0L) {
                val err = "Exported GLB model file not found at ${finalGlbFile.name}."
                logs.add("ERROR: $err")
                return@withContext ExecutionResult(
                    success = false,
                    vertexCount = vertexCount,
                    faceCount = faceCount,
                    executionTimeMs = executionTimeMs,
                    logs = logs,
                    errorMessage = err
                )
            }

            val glbBytes = finalGlbFile.readBytes()
            val glbBase64 = "data:model/gltf-binary;base64," + Base64.encodeToString(glbBytes, Base64.NO_WRAP)
            logs.add("GLB binary loaded successfully (${glbBytes.size} bytes).")
            logs.add("Vertices: $vertexCount | Faces: $faceCount | Time: ${executionTimeMs}ms")

            return@withContext ExecutionResult(
                success = true,
                glbBase64 = glbBase64,
                vertexCount = vertexCount,
                faceCount = faceCount,
                executionTimeMs = executionTimeMs,
                logs = logs
            )
        } catch (e: Exception) {
            val parseErr = "Failed to parse Blender result.json: ${e.message}"
            logs.add("ERROR: $parseErr")
            return@withContext ExecutionResult(
                success = false,
                executionTimeMs = totalTimeMs,
                logs = logs,
                errorMessage = parseErr
            )
        }
    }

    fun isEngineProcessAlive(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val targetProcess = "${context.packageName}$PROCESS_NAME_SUFFIX"
            am.runningAppProcesses?.any { it.processName == targetProcess } == true
        } catch (_: Exception) {
            false
        }
    }

    fun killEngineProcess(context: Context) {
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val targetProcess = "${context.packageName}$PROCESS_NAME_SUFFIX"
            am.runningAppProcesses?.find { it.processName == targetProcess }?.let { proc ->
                android.os.Process.killProcess(proc.pid)
            }
        } catch (_: Exception) {}
    }

    private fun bringMainActivityToFront(context: Context) {
        try {
            val bringToFront = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(bringToFront)
        } catch (_: Exception) {}
    }
}
