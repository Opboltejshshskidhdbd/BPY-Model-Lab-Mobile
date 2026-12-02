package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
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
    private const val PROCESS_NAME_SUFFIX = ":engine"
    private const val ENGINE_WAKE_LOCK_TAG = "engine"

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
        robloxPrep: BpyEngine.RobloxPrepOptions? = null,
        onProgress: (String) -> Unit = {}
    ): ExecutionResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val logs = mutableListOf<String>()

        logs.add("=== Native Blender 5.3 On-Device Engine ===")

        val engineDir = File(context.filesDir, "engine")
        if (!engineDir.exists()) {
            engineDir.mkdirs()
        }

        val outDir = File(engineDir, "out")
        if (!outDir.exists()) {
            outDir.mkdirs()
        }

        // 1. Clean previous run outputs
        val resultFile = File(outDir, "result.json")
        val glbFile = File(outDir, "model.glb")
        resultFile.delete()
        glbFile.delete()

        // 2. Write user_script.py
        val userScriptFile = File(engineDir, "user_script.py")
        userScriptFile.writeText(script)

        // 3. Ensure engine_wrapper.py is copied from assets into engineDir
        val wrapperFile = File(engineDir, "engine_wrapper.py")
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

        // 4. Write job.json next to engine_wrapper.py
        try {
            val jobJson = JSONObject().apply {
                put("script_path", userScriptFile.absolutePath)
                put("out_dir", outDir.absolutePath)
                val robloxObj = JSONObject().apply {
                    put("enabled", robloxPrep?.enabled ?: false)
                    put("bakeColors", robloxPrep?.bakeColors ?: false)
                    put("placeOnGround", robloxPrep?.placeOnGround ?: false)
                    robloxPrep?.maxTriangles?.let { put("maxTriangles", it) }
                    robloxPrep?.targetSize?.let { put("targetSize", it.toDouble()) }
                }
                put("roblox", robloxObj)
            }
            File(engineDir, "job.json").writeText(jobJson.toString())
        } catch (e: Exception) {
            val err = "Failed to write job.json: ${e.message}"
            logs.add("ERROR: $err")
            return@withContext ExecutionResult(
                success = false,
                executionTimeMs = System.currentTimeMillis() - startTime,
                logs = logs,
                errorMessage = err
            )
        }

        // 5. Write blender_args.txt in context.filesDir
        try {
            val argsFile = File(context.filesDir, "blender_args.txt")
            argsFile.writeText("-b --python ${wrapperFile.absolutePath}\n")
        } catch (e: Exception) {
            val err = "Failed to write blender_args.txt: ${e.message}"
            logs.add("ERROR: $err")
            return@withContext ExecutionResult(
                success = false,
                executionTimeMs = System.currentTimeMillis() - startTime,
                logs = logs,
                errorMessage = err
            )
        }

        // 6. Check if first run (extracting runtime)
        val runtimeMarker = File(context.filesDir, "blender/5.3")
        val isFirstRun = !runtimeMarker.exists()

        // The run is allowed ten minutes. A user who needs longer should raise this
        // rather than have the app decide what they wanted; the Stop button is always
        // there for a run that is going the wrong way.
        val timeoutMs = 600_000L

        // ---- keep the machine awake for the length of the run ------------------
        //
        // The engine is a process of its own. When the screen goes off, or the app is
        // put down, Android treats that process as a background one: the device goes
        // idle, the processor is suspended, and the engine is killed within a second or
        // two — which showed up as "the engine exited unexpectedly", with nothing
        // written and no way to tell why.
        //
        // A wake lock stops the processor from being suspended, and a foreground service
        // stops the app's own process from being treated as a cacheable one. The service
        // alone is not enough, because it lives in the app's process and the engine does
        // not; only the wake lock reaches the engine.
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "bpy:engine:$ENGINE_WAKE_LOCK_TAG"
        )?.apply {
            setReferenceCounted(false)
            acquire(timeoutMs + 60_000L)
        }
        EngineRunService.start(context)

        try {

        if (isFirstRun) {
            onProgress("First-time engine setup, please wait (extracting runtime)...")
            logs.add("First launch detected: unpacking blender_runtime.zip (~200MB), this may take up to 2-3 minutes...")
        } else {
            onProgress("Running Blender 5.3...")
            logs.add("Launching headless Blender 5.3...")
        }

        // 7. Make sure a previous engine process is really gone before starting a new one
        // (a repair run starts right after the previous run; relaunching into a dying process crashes).
        if (isEngineProcessAlive(context)) {
            killEngineProcess(context)
            waitForEngineExit(context, 6000L)
        }

        // Start EngineActivity
        try {
            val intent = Intent().setClassName(context.packageName, ENGINE_ACTIVITY_CLASS).apply {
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

        // 8. Polling loop
        //
        // The loop ends when the engine writes its result, when the engine dies, or when
        // the run reaches its ten-minute limit. While it waits it tells the user what is
        // happening, so a long run never looks like a stuck one.
        val pollIntervalMs = 500L
        var elapsed = 0L
        var lastReportMs = 0L
        // Whether the engine's process was ever seen. If it was not, the failure was not
        // a crash: Android never let the app open it.
        var engineEverAppeared = false

        while (elapsed < timeoutMs) {
            delay(pollIntervalMs)
            elapsed += pollIntervalMs

            if (isEngineProcessAlive(context)) engineEverAppeared = true

            // Check if result.json exists
            if (resultFile.exists() && resultFile.length() > 0) {
                break
            }

            // The engine died without producing a result.
            if (elapsed >= 2000L && !isEngineProcessAlive(context) && !resultFile.exists()) {
                // There are two different reasons for this, and they need different
                // answers. If the process never appeared at all, Android refused to let
                // the app open it — an app in the background may not start an activity,
                // and the refusal is silent. If it appeared and then went, the engine
                // itself failed.
                val neverStarted = !engineEverAppeared
                logs.add(
                    if (neverStarted) {
                        "ERROR: Android did not let the app open the engine while it was in the background."
                    } else {
                        "ERROR: Engine process died prematurely during initialization."
                    }
                )
                killEngineProcess(context)
                bringMainActivityToFront(context)
                return@withContext ExecutionResult(
                    success = false,
                    executionTimeMs = System.currentTimeMillis() - startTime,
                    logs = logs,
                    errorMessage = if (neverStarted) {
                        "The engine could not be started in the background."
                    } else {
                        "Engine process exited unexpectedly."
                    }
                )
            }

            // ---- tell the user what the machine is doing -------------------
            // Every two seconds is often enough to be reassuring and rare enough not to
            // flood the status line.
            if (elapsed - lastReportMs >= 2000L) {
                lastReportMs = elapsed
                val mins = elapsed / 60_000
                val secs = (elapsed % 60_000) / 1000
                val clock = if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
                onProgress("Running Blender... ${clock}")
            }
        }

        // Always kill background process and bring MainActivity to front
        killEngineProcess(context)
        bringMainActivityToFront(context)
        waitForEngineExit(context, 4000L)

        val totalTimeMs = System.currentTimeMillis() - startTime

        if (!resultFile.exists()) {
            val timeoutSec = timeoutMs / 1000
            val timeoutErr = "Blender execution timed out after ${timeoutSec}s."
            logs.add("ERROR: $timeoutErr")
            return@withContext ExecutionResult(
                success = false,
                executionTimeMs = totalTimeMs,
                logs = logs,
                errorMessage = timeoutErr
            )
        }

        // 9. Parse result.json
        try {
            val jsonStr = resultFile.readText()
            val json = JSONObject(jsonStr)
            val ok = json.optBoolean("ok", false)
            val error = if (json.isNull("error")) null else json.optString("error", "").ifBlank { null }
            val engineLogs = json.optJSONArray("logs")
            if (engineLogs != null) {
                for (i in 0 until engineLogs.length()) {
                    logs.add(engineLogs.optString(i))
                }
            }
            val blenderVer = json.optString("blender", "")
            val vertexCount = json.optInt("vertexCount", 0)
            val faceCount = json.optInt("faceCount", 0)
            val durationMs = json.optLong("durationMs", totalTimeMs)

            if (!ok || error != null) {
                logs.add("ERROR: ${error ?: "Script execution failed."}")
                return@withContext ExecutionResult(
                    success = false,
                    executionTimeMs = durationMs,
                    logs = logs,
                    errorMessage = error ?: "Execution failed"
                )
            }

            // Success: Read GLB file
            val glbPath = if (json.isNull("glb")) glbFile.absolutePath else json.optString("glb", glbFile.absolutePath)
            val finalGlbFile = File(glbPath)
            if (!finalGlbFile.exists() || finalGlbFile.length() == 0L) {
                val err = "Exported GLB model file not found at ${finalGlbFile.name}."
                logs.add("ERROR: $err")
                return@withContext ExecutionResult(
                    success = false,
                    vertexCount = vertexCount,
                    faceCount = faceCount,
                    executionTimeMs = durationMs,
                    logs = logs,
                    errorMessage = err
                )
            }

            val glbBytes = finalGlbFile.readBytes()
            val glbBase64 = "data:model/gltf-binary;base64," + Base64.encodeToString(glbBytes, Base64.NO_WRAP)
            logs.add("GLB binary loaded successfully (${glbBytes.size} bytes).")
            logs.add("Vertices: $vertexCount | Faces: $faceCount | Time: ${durationMs}ms")
            if (blenderVer.isNotEmpty()) {
                logs.add("Blender Version: $blenderVer")
            }

            return@withContext ExecutionResult(
                success = true,
                glbBase64 = glbBase64,
                vertexCount = vertexCount,
                faceCount = faceCount,
                executionTimeMs = durationMs,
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
        } finally {
            // The lock and the service belong to the run, not to the app. Every exit from
            // the run passes through here, including the ones that leave early.
            wakeLock?.release()
            EngineRunService.stop(context)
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

    private suspend fun waitForEngineExit(context: Context, maxMs: Long) {
        var waited = 0L
        while (waited < maxMs && isEngineProcessAlive(context)) {
            delay(100)
            waited += 100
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

    /**
     * Brings the app's own activity to the front.
     *
     * The engine is an Activity in another process, and Android can refuse to start an
     * activity for an app that is in the background. From the MCP connector that matters
     * in exactly the case the connector is for: the user is at a desktop and the phone is
     * on the table. A refused launch looks like an engine process that appears and dies
     * within two seconds, with nothing written.
     */
    fun foregroundApp(context: Context) {
        bringMainActivityToFront(context)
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
