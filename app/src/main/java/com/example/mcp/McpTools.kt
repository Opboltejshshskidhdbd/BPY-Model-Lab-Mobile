package com.example.mcp

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.example.ai.AiServiceFactory
import com.example.ai.AiSettings
import com.example.ai.BpyKnowledge
import com.example.data.db.AppDatabase
import com.example.data.model.ExecutionResult
import com.example.data.model.ScriptEntity
import com.example.engine.NativeBlenderEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The tools the phone offers to an MCP client, and the handlers behind them.
 *
 * The point of this class is that a desktop agent does not have to know anything about
 * Blender on Android: it asks for a helper reference, sends a script, and gets a model
 * back. `bpy_helpers` is deliberately first, because an agent that knows the helper
 * library writes a good script on the first attempt instead of guessing at Blender's
 * primitive API.
 */
class McpTools(private val context: Context) {

    init {
        // The connector can be started before any screen is shown, and the AI settings are
        // normally initialised by the app. Initialising again is harmless, so the
        // generate-from-prompt tool never meets an unloaded preferences store.
        AiSettings.init(context)
    }

    // -------------------------------------------------------------------------
    // The catalogue
    // -------------------------------------------------------------------------

    fun instructions(): String =
        "This is BPy Model Lab on an Android phone running real headless Blender 5.3. " +
            "Call bpy_helpers first for the helper library every script can use. " +
            "Then bpy_run_script with a script to build a model, and read bpy://model.glb for the result. " +
            "A script is plain Blender Python: bpy, bmesh, mathutils and numpy are available. " +
            "There are no textures on disk; make_pbr generates them procedurally."

    fun list(): JSONArray = JSONArray()
        .put(tool("bpy_helpers", "List the helper functions available to every script (cube, sweep, loft, make_pbr and the rest) and the procedural PBR material kinds.", schema()))
        .put(tool("bpy_run_script", "Run Blender Python on the phone. Pass a full script, or a scriptId from the library. Returns vertex and face counts, the logs and a link to the exported GLB. This can take minutes on a heavy model.", schema(
            "script" to str("Blender Python to run"),
            "scriptId" to num("A saved script id from bpy_list_scripts"),
            "title" to str("Optional title to save this script under in the library")
        )))
        .put(tool("bpy_generate", "Turn a plain-language description into a model using the phone's configured AI provider, then run it. Needs an AI provider with a key set up in the app.", schema(
            "prompt" to str("What to build, in plain language"),
            "title" to str("Optional title to save the generated script under")
        )))
        .put(tool("bpy_list_scripts", "List the scripts saved on this phone, newest first.", schema()))
        .put(tool("bpy_get_script", "Return the code of a saved script.", schema("id" to num("The script id"))))
        .put(tool("bpy_save_script", "Save a script into the phone's library without running it.", schema(
            "title" to str("A name for the script"),
            "code" to str("The Blender Python")
        )))
        .put(tool("bpy_get_status", "Whether the engine is available, whether a run is in progress, and what the last run produced.", schema()))
        .put(tool("bpy_diagnostics", "Report the engine's own state on this phone: whether its runtime is unpacked, whether the native libraries were extracted to disk, what the last crash said, and whether the engine process is running. Use this when a run will not start.", schema()))
        .put(tool("bpy_repair_runtime", "Throw away the unpacked Blender runtime on this phone so the next run unpacks it again from scratch. Use when diagnostics show the runtime present but every run still dies at once — that is what an interrupted first-run extraction looks like. The next run takes two to three minutes.", schema()))
        .put(tool("bpy_get_viewport", "A PNG screenshot of the app's current 3D viewport, so you can see the model you just made. Only works while the app is on screen.", schema()))

    private fun tool(name: String, description: String, inputSchema: JSONObject) = JSONObject()
        .put("name", name).put("description", description).put("inputSchema", inputSchema)

    private fun schema(vararg props: Pair<String, JSONObject>) = JSONObject()
        .put("type", "object")
        .put("properties", JSONObject().also { o -> props.forEach { (k, v) -> o.put(k, v) } })
        .put("required", JSONArray())

    private fun str(description: String) = JSONObject().put("type", "string").put("description", description)
    private fun num(description: String) = JSONObject().put("type", "number").put("description", description)

    // -------------------------------------------------------------------------
    // The calls
    // -------------------------------------------------------------------------

    fun call(name: String, args: JSONObject): JSONObject = when (name) {
        "bpy_helpers" -> textResult(helperReference())
        "bpy_run_script" -> runScript(args)
        "bpy_generate" -> generate(args)
        "bpy_list_scripts" -> listScripts()
        "bpy_get_script" -> getScript(args)
        "bpy_save_script" -> saveScript(args)
        "bpy_get_status" -> textResult(statusText())
        "bpy_diagnostics" -> textResult(diagnostics())
        "bpy_repair_runtime" -> repairRuntime()
        "bpy_get_viewport" -> screenshot()
        else -> textResult("Unknown tool: $name", isError = true)
    }

    /** A run is one at a time; a second caller gets told rather than fighting over files. */
    private fun runScript(args: JSONObject): JSONObject {
        val scriptId = if (args.has("scriptId")) args.optLong("scriptId", -1L) else -1L
        val script = when {
            args.has("script") -> args.optString("script", "")
            scriptId > 0 -> runBlocking {
                AppDatabase.getDatabase(context).scriptDao().getScriptById(scriptId)?.code
            } ?: return textResult("No saved script with id $scriptId.", isError = true)
            else -> McpState.currentCode.ifBlank {
                return textResult("Nothing to run. Pass a `script`, or a `scriptId` from bpy_list_scripts.", isError = true)
            }
        }
        if (script.isBlank()) return textResult("The script is empty.", isError = true)
        if (!NativeBlenderEngine.isAvailable(context)) {
            return textResult("The Blender engine is not available on this phone (needs arm64-v8a with the engine bundle installed).", isError = true)
        }
        if (!McpState.running.compareAndSet(false, true)) {
            return textResult("A script is already running on this phone. Wait for it to finish, then try again.", isError = true)
        }
        // The guard window is declared out here because a finally block cannot see a
        // variable declared inside its try. It has to be reachable when the run ends,
        // however it ends, or the one-pixel window would be left on the screen.
        var guard: android.view.View? = null
        try {
            // The engine is an Activity in another process, and Android refuses to start
            // an activity for an app that is in the background. A one-pixel window on the
            // screen makes the app one that has a visible window, which is the exemption
            // the platform offers; without it the engine's process appears and is killed
            // a moment later, and the run dies saying nothing.
            //
            // The app is also brought forward when it can be, which is nicer to watch:
            // the model being built appears on the phone.
            guard = showGuard()
            NativeBlenderEngine.foregroundApp(context)
            Thread.sleep(500)

            var result = runBlocking { NativeBlenderEngine.execute(context, script) }

            // The first attempt is made with the app wherever it happens to be. If the
            // engine was never even started, the phone refused to let an app in the
            // background open it — and the way out is for the user to bring the app
            // forward. So the run waits a little and tries again, which succeeds the
            // moment the app is on screen.
            if (result.errorMessage?.contains("could not be started in the background") == true) {
                val opened = runBlocking { waitForTheAppToComeForward(WAIT_FOR_APP_MS) }
                result = if (opened) {
                    runBlocking { NativeBlenderEngine.execute(context, script) }
                } else {
                    result
                }
            }

            // A run that dies at once, with nothing written, is almost always the phone
            // stopping the app's background work rather than the script being wrong. The
            // message says so, because "the engine exited unexpectedly" tells a caller
            // nothing and sends it looking for a bug in its own script.
            if (!result.success && result.errorMessage?.contains("exited unexpectedly") == true) {
                return if (!BackgroundAccess.isUnrestricted(context)) {
                    textResult(
                        BackgroundAccess.explanation() +
                            "\n\nOpen the BPy connector tab on the phone and tap " +
                            "\"Allow background access\".",
                        isError = true
                    )
                } else {
                    textResult(
                        "The engine stopped before the script began. This phone is set to " +
                            "Optimised battery usage; if the app was in the background when " +
                            "the call arrived, that is what killed it. Put the app on screen " +
                            "and try again, or set Background usage to Unrestricted.",
                        isError = true
                    )
                }
            }
            if (result.errorMessage?.contains("could not be started in the background") == true) {
                return textResult(
                    "Overlay guard window: " +
                        (if (guard != null) "shown" else "NOT shown (overlay permission granted: ${canDrawOverlays()})") +
                        ".\n\n" +
                    "The phone would not let the app open the engine while it was in the " +
                        "background.\n\nOpen BPy Model Lab on the phone once — the run starts " +
                        "as soon as it is on screen. On some phones this is a separate " +
                        "permission: Settings → Apps → BPy Model Lab → Other permissions or " +
                        "Special app access → allow background pop-ups.",
                    isError = true
                )
            }
            if (args.has("title")) {
                val title = args.optString("title", "From connector")
                runBlocking {
                    val id = AppDatabase.getDatabase(context).scriptDao().insertScript(
                        ScriptEntity(title = title, code = script, category = "Connector")
                    )
                    McpState.currentTitle = title
                    McpState.currentCode = script
                    id
                }
            }
            return resultText(result)
        } finally {
            hideGuard(guard)
            McpState.running.set(false)
        }
    }

    private fun generate(args: JSONObject): JSONObject {
        val prompt = args.optString("prompt", "")
        if (prompt.isBlank()) return textResult("Pass a `prompt` describing what to build.", isError = true)
        val service = AiServiceFactory.getService(AiSettings.selectedProvider())
        val generated = runBlocking { service.generateBpyScript(prompt) }
        val code = generated.getOrNull()
            ?: return textResult("The AI could not write a script: ${generated.exceptionOrNull()?.message}", isError = true)
        val forwarded = JSONObject(args.toString()).put("script", code)
        return runScript(forwarded)
    }

    private fun listScripts(): JSONObject {
        val scripts = runBlocking { AppDatabase.getDatabase(context).scriptDao().getAllScripts().first() }
        if (scripts.isEmpty()) return textResult("The library is empty. Run a script with a `title` to save one.")
        val lines = scripts.joinToString("\n") { "${it.id}: ${it.title}  [${it.category}]" }
        return textResult("${scripts.size} saved script(s):\n$lines")
    }

    private fun getScript(args: JSONObject): JSONObject {
        val id = args.optLong("id", -1L)
        if (id <= 0) return textResult("Pass the script `id` from bpy_list_scripts.", isError = true)
        val script = runBlocking { AppDatabase.getDatabase(context).scriptDao().getScriptById(id) }
            ?: return textResult("No saved script with id $id.", isError = true)
        return textResult("# ${script.title}\n\n${script.code}")
    }

    private fun saveScript(args: JSONObject): JSONObject {
        val title = args.optString("title", "").ifBlank { "From connector" }
        val code = args.optString("code", "")
        if (code.isBlank()) return textResult("Pass `code` — the Blender Python to save.", isError = true)
        val id = runBlocking {
            AppDatabase.getDatabase(context).scriptDao().insertScript(
                ScriptEntity(title = title, code = code, category = "Connector")
            )
        }
        McpState.currentTitle = title
        McpState.currentCode = code
        return textResult("Saved as $title with id $id.")
    }

    private fun statusText(): String {
        val last = McpState.lastResult.value
        return buildString {
            append("Engine available: ").append(NativeBlenderEngine.isAvailable(context)).append('\n')
            append("Run in progress: ").append(McpState.running.get()).append('\n')
            if (last != null) {
                append("Last run: ").append(if (last.success) "succeeded" else "failed")
                append(" in ").append(last.executionTimeMs).append("ms")
                append(", ").append(last.vertexCount).append(" vertices, ")
                append(last.faceCount).append(" faces\n")
                if (!last.success) append("Error: ").append(last.errorMessage).append('\n')
            } else {
                append("Nothing has run yet in this session.\n")
            }
            append("Model resource: ").append(if (McpState.lastModelPath.value != null) MODEL_URI else "none")
        }
    }

    /**
     * What the engine looks like from the inside.
     *
     * A run that will not start is the hardest kind of failure to see, because the app
     * only knows that the process died. This reports the things that decide whether it
     * can start at all: whether the runtime was unpacked, whether the native libraries
     * were put on disk where Python can load them, what the last crash said, and whether
     * the engine process is running right now.
     */
    private fun diagnostics(): String {
        val files = context.filesDir
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val libBlender = File(nativeDir, "libblender.so")
        val libPython = File(nativeDir, "libpython3.13.so")
        val runtimeMarker = File(files, "blender/5.3")
        val argsFile = File(files, "blender_args.txt")
        val crashFile = File(files, "last_crash.txt")
        val engineDir = File(files, "engine")

        return buildString {
            append("ANDROID ").append(android.os.Build.VERSION.RELEASE)
            append(" (sdk ").append(android.os.Build.VERSION.SDK_INT).append(")\n")
            append("nativeLibraryDir: ").append(nativeDir).append('\n')
            append("  libblender.so on disk: ").append(libBlender.exists()).append('\n')
            append("  libpython3.13.so on disk: ").append(libPython.exists()).append('\n')
            append("  the directory has files in it: ")
            append(File(nativeDir).list()?.size ?: 0).append('\n')
            append("engine runtime unpacked (files/blender/5.3): ")
            append(runtimeMarker.exists()).append('\n')
            append("blender_args.txt: ")
            append(if (argsFile.exists()) argsFile.readText().trim() else "(missing)").append('\n')
            append("engine directory: ").append(engineDir.absolutePath).append('\n')
            engineDir.listFiles()?.forEach { f ->
                append("  ").append(f.name).append("  ").append(f.length()).append(" bytes\n")
            }
            append("engine process alive: ")
            append(NativeBlenderEngine.isEngineProcessAlive(context)).append('\n')
            append("background access unrestricted: ")
            append(BackgroundAccess.isUnrestricted(context)).append('\n')
            if (!BackgroundAccess.isUnrestricted(context)) {
                append("  (Optimised battery usage lets Android kill a background run.)\n")
            }
            append("display over other apps allowed: ")
            append(canDrawOverlays()).append('\n')
            append("app on screen right now: ")
            append(McpState.appInForeground.get()).append('\n')
            append("last crash: ")
            append(
                if (crashFile.exists() && crashFile.length() > 0) {
                    "\n" + crashFile.readText().take(1500)
                } else {
                    "(none recorded)"
                }
            )
        }
    }

    /**
     * Throws away the unpacked Blender runtime.
     *
     * The runtime is unpacked on the engine's first run. If that first run was interrupted
     * — the app was killed, the phone rebooted mid-extraction — the marker that says the
     * runtime is there still exists, but the Python inside it is only partly written, and
     * Blender then exits at once with nothing said. Deleting the whole thing and removing
     * the marker makes the engine unpack it again from scratch, which is the one thing
     * that reliably puts a broken extraction right.
     */
    private fun repairRuntime(): JSONObject {
        val files = context.filesDir
        val runtime = File(files, "blender")
        val removed = if (runtime.exists()) runtime.deleteRecursively() else false
        File(files, "blender_args.txt").delete()
        // The engine's own out directory holds the results of previous runs; they are gone
        // with the runtime, so the app's "last model" no longer points at a real file.
        McpState.publish(null, null)
        return textResult(buildString {
            if (removed || !runtime.exists()) {
                append("The unpacked runtime was thrown away.\n")
                append("The next run unpacks it again from the 69MB archive in the app — that takes two to three minutes and reports its progress in the app.\n")
                append("Run the script again afterwards, and expect the first one to be slow.")
            } else {
                append("The runtime directory could not be removed. Check that the app is not running a script.")
            }
        })
    }

    private fun resultText(result: ExecutionResult): JSONObject {
        // The model is put where the app's viewport looks for it, so a model built by the
        // connector appears in the app like any other. The engine writes to its own out
        // directory; the viewer reads from the cache.
        val modelPath = result.glbFilePath ?: writeModelToCache(result.glbBase64)
        McpState.publish(result, modelPath)
        val text = buildString {
            if (result.success) {
                append("Model built successfully.\n")
                append("Vertices: ").append(result.vertexCount)
                append(", faces: ").append(result.faceCount)
                append(", time: ").append(result.executionTimeMs).append("ms\n")
                append("Read the model with resources/read uri=").append(MODEL_URI).append('\n')
            } else {
                append("The run failed: ").append(result.errorMessage).append('\n')
            }
            if (result.logs.isNotEmpty()) {
                append("\nLogs:\n")
                append(result.logs.take(40).joinToString("\n"))
            }
        }
        return textResult(text, isError = !result.success)
    }

    // -------------------------------------------------------------------------
    // A screenshot of the viewport, so an agent can see what it made
    // -------------------------------------------------------------------------

    /**
     * A picture of what the viewport is showing.
     *
     * The picture is taken from the renderer's own canvas rather than from the WebView.
     * Drawing a WebView gives an empty image whenever the app is not on screen, because
     * the surface has not been rendered; the canvas keeps the last frame it drew, so this
     * works with the phone in a pocket — which is when a connector is most often used.
     */
    private fun screenshot(): JSONObject {
        val view = McpState.webView
            ?: return textResult("No viewport is open yet.", isError = true)
        val latch = CountDownLatch(1)
        var dataUrl: String? = null
        Handler(Looper.getMainLooper()).post {
            try {
                view.evaluateJavascript(
                    "(function(){var c=document.querySelector('canvas');" +
                        "return c?c.toDataURL('image/png'):'';})();"
                ) { value ->
                    dataUrl = value?.trim('"')?.takeIf { it.startsWith("data:image/png") }
                    latch.countDown()
                }
            } catch (_: Throwable) {
                latch.countDown()
            }
        }
        latch.await(10, TimeUnit.SECONDS)
        val url = dataUrl
            ?: return textResult(
                "The viewport has not rendered anything yet. Run a script first.",
                isError = true
            )
        val encoded = url.substringAfter("base64,", "")
        return JSONObject().put("content", JSONArray().put(
            JSONObject().put("type", "image").put("data", encoded).put("mimeType", "image/png")
        ))
    }

    // -------------------------------------------------------------------------
    // Resources
    // -------------------------------------------------------------------------

    fun resourceList(): JSONArray = JSONArray()
        .put(JSONObject().put("uri", MODEL_URI).put("name", "The last model")
            .put("mimeType", "model/gltf-binary"))
        .put(JSONObject().put("uri", HELPERS_URI).put("name", "The BPy helper library")
            .put("mimeType", "text/markdown"))

    fun readResource(uri: String): JSONArray = when (uri) {
        HELPERS_URI -> JSONArray().put(JSONObject().put("uri", uri)
            .put("mimeType", "text/markdown").put("text", helperReference()))
        MODEL_URI -> {
            val path = McpState.lastModelPath.value
            val file = path?.let { File(it) }?.takeIf { it.exists() }
            if (file == null) {
                JSONArray().put(JSONObject().put("uri", uri)
                    .put("mimeType", "text/plain")
                    .put("text", "No model has been built yet. Run a script first."))
            } else {
                JSONArray().put(JSONObject().put("uri", uri)
                    .put("mimeType", "model/gltf-binary")
                    .put("blob", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)))
            }
        }
        else -> JSONArray().put(JSONObject().put("uri", uri)
            .put("mimeType", "text/plain").put("text", "Unknown resource: $uri"))
    }

    // -------------------------------------------------------------------------
    // The helper reference — an agent should read this before writing a script
    // -------------------------------------------------------------------------

    private fun helperReference(): String = buildString {
        append("# BPy helper library\n\n")
        append("Every script is run with these already defined, so a script does not have to ")
        append("write boilerplate. `bpy`, `bmesh`, `math`, `random`, `mathutils` and `numpy` are available.\n\n")
        append("## Primitives\n")
        append("- cube(name, loc, scale=(1,1,1), mat=None, bevel=0.0, rot=None)\n")
        append("- cylinder(name, loc, radius=0.5, depth=1.0, vertices=24, mat=None, rot=None, scale=None, smooth=False)\n")
        append("- cone(name, loc, radius1=1.0, radius2=0.0, depth=1.0, vertices=24, mat=None, rot=None, scale=None, smooth=False)\n")
        append("- uv_sphere(name, loc, radius=0.5, mat=None, scale=None, segments=24, rings=14, rot=None)\n")
        append("- ico(name, loc, scale=(1,1,1), mat=None, subdivisions=1, radius=1.0, rot=None)\n")
        append("- torus(name, loc, major_radius=1.0, minor_radius=0.25, mat=None, rot=None, major_segments=32, minor_segments=12)\n")
        append("- beam(name, start, end, width=0.1, depth=None, mat=None)\n")
        append("- limb(name, start, end, r1=0.1, r2=None, mat=None, vertices=12)\n")
        append("- ring(name, center, radius, mat=None, segments=40, thickness=0.05)\n")
        append("- prism(name, outline, depth, mat=None, loc=(0,0,0), rot=None)\n\n")
        append("## Organic and hard-surface forms\n")
        append("- sweep(name, path, radii, mat=None, segments=16, power=2.0, aspect=1.0, caps=True, samples=6, smooth=True) — limbs, necks, tails, hoses, pipes\n")
        append("- loft(name, sections, mat=None, caps=True, smooth=True) — torsos, hulls, helmets, bodies\n")
        append("- section(center, width, height, axis=\"Y\", power=2.0, segments=24) — a ring for loft; power 2 is an ellipse, 3 to 5 a rounded box\n")
        append("- parametric_profile(rings, segments=24, mat=None, name=\"Profile\") — rings = [(height, radius, twist_radians), ...] for vases, columns, bottles\n")
        append("- catmull(points, samples=6) — a smooth path through points, for sweep\n\n")
        append("## Modifiers and shaping\n")
        append("- subsurf(obj, levels=1, smooth=True) — never above 2\n")
        append("- bevel(obj, width=0.01, segments=2)\n")
        append("- jitter(obj, amount=0.03, seed=1)\n")
        append("- mirror_x(obj, name=None, center_x=0.0) — build one side, mirror the other\n\n")
        append("## Materials\n")
        append("- make_mat(name, color, metallic=0.0, roughness=0.6, emission=None, emission_strength=2.0, alpha=1.0)\n")
        append("- make_pbr(name, kind=\"bumps\", color=(0.5,0.5,0.5), color2=None, metallic=0.0, roughness=0.5, rough_var=0.3, normal_strength=2.0, tiles=(1,1), size=256, seed=1, rotate=False, emission=None, emission_strength=2.0)\n")
        append("  Procedural PBR kinds: leather, brushed, hammered, damascus, scales, wood, stone, weave, carbon, tread, panels, flake, bumps.\n")
        append("  Textures are generated with numpy at run time, so no image files are needed.\n\n")
        append("## Utilities\n")
        append("- lerp(a, b, t), clamp(x, lo=0.0, hi=1.0)\n\n")
        append("## How to build good geometry\n\n")
        append(BpyKnowledge.select(""))
    }

    /**
     * Writes a model into the place the app's viewport reads from.
     *
     * The engine keeps its output in its own directory, and the viewer reads from the
     * cache. A model built by the connector is a real model, so it belongs in the cache
     * with the others — which is also what puts it on the phone's screen.
     */
    private fun writeModelToCache(glbBase64: String?): String? {
        val b64 = glbBase64 ?: return null
        return try {
            val payload = if (b64.startsWith("data:")) b64.substringAfter(',') else b64
            val bytes = android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
            val dir = File(context.cacheDir, "viewer").apply { mkdirs() }
            val file = File(dir, "model_${System.currentTimeMillis()}.glb")
            file.writeBytes(bytes)
            dir.listFiles { f -> f.name.startsWith("model_") && f.name.endsWith(".glb") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(3)
                ?.forEach { it.delete() }
            file.absolutePath
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Waits for the app to be brought to the front.
     *
     * Android does not let an app in the background open an activity, and the refusal is
     * silent: the engine's process appears and is killed a moment later, with nothing
     * written. The one thing that fixes it is the app being on screen, so the run waits
     * for that rather than failing at once.
     *
     * The app publishes whether its screen is on top, which is more reliable than asking
     * the system for the running tasks: that list is restricted on newer versions of
     * Android and comes back empty for anything but the caller's own app.
     */
    private suspend fun waitForTheAppToComeForward(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (McpState.appInForeground.get()) return true
            kotlinx.coroutines.delay(500)
        }
        return false
    }

    /**
     * Puts a one-pixel window on the screen for as long as the run lasts.
     *
     * The engine is a NativeActivity, and Android does not let an app in the background
     * open an activity: the attempt is refused silently, the engine's process appears and
     * is killed a moment later, and the run dies saying nothing. The exemption the
     * platform offers is an app that has a visible window.
     *
     * A window one pixel across is a visible window. It shows nothing, it takes no space,
     * and while it is there the app is allowed to open the engine. It is the same trick
     * the engine's own activity uses — translucent, a pixel wide, out of the recents.
     *
     * The screen still has to be on. Android allows no activity to start at all on a
     * screen that is off; that is a rule of the platform, not something an app can
     * work around.
     */
    private fun showGuard(): android.view.View? {
        if (!canDrawOverlays()) return null
        var shown: android.view.View? = null
        // WindowManager.addView needs a thread with a looper. A tool call arrives on a
        // worker thread from the server's pool, and that thread has none: the old code
        // threw here, the catch swallowed it, and the guard window was never on screen,
        // even with "Display over other apps" switched on. So the window is added on the
        // main thread, and a failure is logged instead of hidden.
        onMainThread {
            try {
                val manager = context.getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager
                    ?: return@onMainThread
                val view = android.view.View(context)
                view.setBackgroundColor(0x00000000)
                val type = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    android.view.WindowManager.LayoutParams.TYPE_PHONE
                }
                val params = android.view.WindowManager.LayoutParams(
                    1, 1, type,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    android.graphics.PixelFormat.TRANSLUCENT
                )
                manager.addView(view, params)
                shown = view
            } catch (t: Throwable) {
                android.util.Log.e("McpTools", "Could not show the guard window", t)
            }
        }
        // The window only becomes visible on the next frame, and the engine must not be
        // started before that.
        if (shown != null) Thread.sleep(300)
        return shown
    }

    private fun hideGuard(view: android.view.View?) {
        if (view == null) return
        onMainThread {
            try {
                val manager = context.getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager
                manager?.removeView(view)
            } catch (t: Throwable) {
                android.util.Log.w("McpTools", "Could not remove the guard window", t)
            }
        }
    }

    /** Runs [block] on the main thread and waits for it, or just runs it if already there. */
    private fun onMainThread(timeoutMs: Long = 3_000L, block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val done = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            try {
                block()
            } finally {
                done.countDown()
            }
        }
        done.await(timeoutMs, TimeUnit.MILLISECONDS)
    }

    /** Whether the user has let the app draw over other apps. */
    fun canDrawOverlays(): Boolean = try {
        android.provider.Settings.canDrawOverlays(context)
    } catch (_: Throwable) {
        false
    }

    /** The screen that asks for it. */
    fun overlaySettingsIntent(): Intent = Intent(
        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        android.net.Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun textResult(text: String, isError: Boolean = false): JSONObject =
        JSONObject().put("content", JSONArray().put(
            JSONObject().put("type", "text").put("text", text)
        )).apply { if (isError) put("isError", true) }

    companion object {
        const val MODEL_URI = "bpy://model.glb"
        const val HELPERS_URI = "bpy://helpers.md"

        /**
         * How long a run waits for the app to be brought to the front.
         *
         * Long enough for a person to notice the notification and tap it, short enough
         * that a client does not sit there for minutes.
         */
        private const val WAIT_FOR_APP_MS = 45_000L
    }
}
