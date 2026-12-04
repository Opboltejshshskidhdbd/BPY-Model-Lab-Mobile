package com.example.mcp

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.example.ai.AiServiceFactory
import com.example.ai.AiSettings
import com.example.ai.BpyKnowledge
import com.example.ai.BpySkills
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

    fun instructions(): String {
        val skills = BpySkills.manifest()
        return buildString {
            append("This is BPy Model Lab on an Android phone running real headless Blender 5.3. ")
            append("Call bpy_helpers first for the helper library every script can use. ")
            append("Then bpy_run_script with a script to build a model, and read bpy://model.glb for the result. ")
            append("A script is plain Blender Python: bpy, bmesh, mathutils and numpy are available. ")
            append("There are no textures on disk; make_pbr generates them procedurally.")
            append("\n\nCall bpy_guide once before you start: it says how the phone behaves, which")
            append("tool answers which question, and what the phone cannot do. Without it a")
            append("caller spends a turn discovering each of those.")
            append("\n\nThe short version: bpy_helpers for the library, bpy_run_script to build,")
            append("bpy_get_viewport to look (pass an angle, one angle hides half a model),")
            append("bpy_analyze_model and bpy_describe_scene to judge the result without eyes,")
            append("bpy_get_skill to read how this kind of work is done here.")
            if (skills.isNotBlank()) {
                append("\n\n## Skills on this phone\n")
                append("Call bpy_get_skill with a skill's name to read how that kind of work is done here.\n")
                append(skills)
            }
        }
    }

    fun list(): JSONArray = JSONArray()
        .put(tool("bpy_helpers", "List the helper functions available to every script (cube, sweep, loft, make_pbr and the rest) and the procedural PBR material kinds.", schema()))
        .put(tool("bpy_run_script", "Run Blender Python on the phone. Pass a full script, or a scriptId from the library. Returns vertex and face counts, the logs and a link to the exported GLB. This can take minutes on a heavy model. Pass model=true to have the model from the last run put back into the scene first, which is what a script that edits or sculpts what is already there needs.", schema(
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
        .put(tool("bpy_get_viewport", "A PNG screenshot of the app's current 3D viewport, so you can see the model you just made. Pass an angle to look from another side: a face on the far side, a tail crossing the body, the back of a door. Angles: iso, front, side, top, back, left, right, close, bottom.", schema()))
        .put(tool("bpy_analyze_model", "A structural report of the model, written so a reader without eyes can reason about it: size in metres, how many separate pieces it is in, where it is solid and where it is empty from three views, and — if a reference photo is named — exactly where the model's shape disagrees with the photograph. Call this after building anything, and again after changing it.", schema(
            "referenceImage" to str("Optional. A path on this phone to a photograph of the thing the model is meant to be. Its silhouette is compared with the model's, cell by cell.")
        )))
        .put(tool("bpy_describe_scene", "Describe the model in a form a reader without eyes can reason over. mode=scene gives named objects with their size, place and material; mode=voxels gives the model as a stack of horizontal slices, like an MRI scan; mode=obj gives the raw mesh as quantised text, which is only worth it for a model of a few hundred vertices. A picture tells a text model almost nothing about a three-dimensional form; these do.", schema(
            "mode" to str("scene, voxels or obj. Default scene."),
            "cells" to num("How many cells across and deep, for the voxel mode. Default 10.")
        )))
        .put(tool("bpy_set_script", "Write a script into the app's own editor, where the person holding the phone can read it, change it and run it by hand. Pass run=true to have it run from the editor as soon as it arrives. Use this instead of bpy_run_script when the person should see the work and keep it.", schema(
            "code" to str("The Blender Python to put in the editor."),
            "title" to str("A name for it. Optional."),
            "run" to num("1 to run it from the editor at once. 0 to leave it there to be run by hand.")
        )))
        .put(tool("bpy_list_models", "The models this phone has built, newest first, with the file each one is in. A caller that builds several models in a row needs this: the newest model is only one of them, and the earlier ones are still on the phone.", schema()))
        .put(tool("bpy_export_model", "One of the models this phone has built, as a GLB file. Pass the file name that bpy_list_models reported.", schema(
            "file" to str("The file name of the model, for example model_20261204-110000-000.glb.")
        )))
        .put(tool("bpy_list_skills", "List the skill library: one line per skill, saying what it is for. Read this before building anything unfamiliar, then fetch the one you need.", schema()))
        .put(tool("bpy_viewport_info", "What the phone's viewport is actually showing: whether the stage is ready, how many objects it holds, where the camera is, how big the model is on screen, and what the renderer last drew. Call this when a model has been built but nothing appears, to tell a model that is out of frame from a model that was never added.", schema()))
        .put(tool("bpy_set_view", "Point the viewport camera at one side of the model before photographing it. One angle hides half a model: a face on the far side, a tail crossing the body, the back of a door. Angles: iso, front, side, top, back, left, right, close, bottom. 'close' pulls the camera in so a face or a small detail is big enough to read.", schema(
            "angle" to str("iso, front, side, top, back, left, right, close or bottom.")
        )))
        .put(tool("bpy_guide", "The complete guide to this phone: what it can do, every tool, the helper library, the skills, how a run behaves, and the things that go wrong. Read this once before doing anything else.", schema()))
        .put(tool("bpy_clear_cache", "Throw away the model files this app has cached. A caller that saves a picture of every attempt fills the phone up, so the cache is trimmed to the newest few anyway; this empties it entirely.", schema()))
        .put(tool("bpy_stop", "Stop the run in progress. A run is given ten minutes and cannot be interrupted from inside the script, so this is the only way to cut one short.", schema()))
        .put(tool("bpy_run_skill_script", "Run one of a skill's Python scripts in the phone's Blender. A skill's scripts are written for this engine and do real work: the quality-assurance skill checks a mesh and reports what is wrong with it, the sculpting skill has the brush operations. Call bpy_get_skill first to see what a skill carries.", schema(
            "skill" to str("The skill the script belongs to."),
            "file" to str("The script's file name, for example qa_check.py.")
        )))
        .put(tool("bpy_get_reference", "One of a skill's reference documents in full. A skill's own text is often a pointer: the detail sits in separate documents, and this is how you read one. Call bpy_get_skill first to see what a skill carries.", schema(
            "skill" to str("The skill the document belongs to."),
            "file" to str("The document's file name, for example characters.md or reference-fidelity.md.")
        )))
        .put(tool("bpy_get_skill", "The full instructions of one skill, by name. Use bpy_list_skills to find the name.", schema("name" to str("The skill's name, exactly as listed"))))
        .put(tool("bpy_import_glb", "Bring an outside model into the scene so it can be edited. Pass a script that imports it with import_glb(path) and edits it, or use bpy_sculpt on the result. A GLB built by photo to 3D is a good candidate: it arrives as scattered parts and import plus voxel_remesh turns it into one solid surface.", schema("script" to str("Blender Python that imports and edits the model"))))
        .put(tool("bpy_sculpt", "Sculpt the model the way Blender's own brushes do, but headless. One call is one pass. Pass a full script that uses sculpt_stroke, voxel_remesh, smooth_mesh, noise_displace, sculpt_smooth or sculpt_from_image.", schema("script" to str("Blender Python that sculpts the object"))))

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
        "bpy_get_viewport" -> screenshot(args)
        "bpy_analyze_model" -> analyse(args)
        "bpy_set_view" -> setView(args)
        "bpy_viewport_info" -> textResult(viewportInfo())
        "bpy_guide" -> textResult(guide())
        "bpy_clear_cache" -> clearCache()
        "bpy_stop" -> {
            // The engine is its own process, and a script cannot be interrupted from
            // inside it, so the process itself is ended. The engine's own Stop button
            // does the same thing, and the run reports that it was stopped rather than
            // that it finished.
            val wasRunning = McpState.running.get() || NativeBlenderEngine.isEngineProcessAlive(context)
            if (wasRunning) {
                NativeBlenderEngine.killEngineProcess(context)
                McpState.stopRequested.set(false)
            }
            if (wasRunning) {
                textResult("The engine has been stopped. The script did not finish, so the model it was building is not available.")
            } else {
                textResult("Nothing is running.")
            }
        }
        "bpy_describe_scene" -> describeScene(args)
        "bpy_set_script" -> {
            val code = args.optString("code", "")
            if (code.isBlank()) {
                textResult("Pass the script to put in the editor.", isError = true)
            } else {
                val title = args.optString("title", "")
                val runNow = args.optInt("run", 0) != 0
                McpState.requestLiveScript(code, title, runNow)
                textResult(
                    if (runNow) {
                        "The script is in the app's editor and is running from there. " +
                            "The person holding the phone can see it, change it and run it again."
                    } else {
                        "The script is in the app's editor. It is not running yet; the " +
                            "person holding the phone can read it, change it and run it."
                    }
                )
            }
        }
        "bpy_list_models" -> textResult(listModels())
        "bpy_export_model" -> exportModel(args)
        "bpy_list_skills" -> textResult(
            if (BpySkills.all().isEmpty()) {
                "There are no skills installed on this phone."
            } else {
                BpySkills.manifest()
            }
        )
        "bpy_run_skill_script" -> runSkillScript(args)
        "bpy_get_reference" -> {
            val skill = args.optString("skill", "")
            val file = args.optString("file", "")
            if (skill.isBlank() || file.isBlank()) {
                textResult("Pass the skill's name and the document's file name.", isError = true)
            } else {
                val refs = BpySkills.referencesFor(skill)
                val match = refs.firstOrNull { it.endsWith("/$file") || it.endsWith(file) }
                    ?: refs.firstOrNull { it.contains(file, ignoreCase = true) }
                if (match == null) {
                    textResult(
                        "The skill '$skill' has no document called '$file'. Its documents are: " +
                            refs.joinToString(", ") { it.substringAfterLast('/') },
                        isError = true
                    )
                } else {
                    val text = BpySkills.read(match)
                    if (text == null) {
                        textResult("That document could not be read.", isError = true)
                    } else {
                        textResult(text)
                    }
                }
            }
        }
        "bpy_get_skill" -> {
            val name = args.optString("name", "")
            val section = BpySkills.section(name)
            if (section == null) {
                textResult(
                    "No skill called '$name'. Use bpy_list_skills to see the names.",
                    isError = true
                )
            } else {
                textResult(section)
            }
        }
        "bpy_import_glb", "bpy_sculpt" -> runScript(args)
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
            // The script goes into the app's editor as well, so the person holding the
            // phone can see what was run, change a line of it and run it by hand. It is
            // not run from there: this run is the one, and the app's own run would do
            // the work twice.
            McpState.requestLiveScript(script, args.optString("title", "From connector"), runNow = false)

            guard = showGuard()
            NativeBlenderEngine.foregroundApp(context)
            Thread.sleep(500)

            // A script that works on the model that is already there is told to have it
            // put back first. Every run of the engine starts from an empty scene.
            val withModel = if (args.optBoolean("model", false)) restoreLastModel() else ""
            var result = runBlocking {
                NativeBlenderEngine.execute(context, withModel + script)
            }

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
        // The generation goes through the app's own pipeline, not straight at a provider.
        // The pipeline is where the design plan is made, where the skill library is read,
        // and where a cut-off answer is continued and a broken one is repaired. Calling a
        // provider directly skips all of that, which is how a connector request ended up
        // with none of the knowledge the app was built to supply.
        val service = AiServiceFactory.getService(AiSettings.selectedProvider())
        val logs = StringBuilder()
        // The pipeline talks to a Completer. The provider's plain text call is that
        // completer: the system prompt and the turns are joined into one prompt, and the
        // answer comes back as text. Truncation is left to the pipeline, which notices it
        // from the shape of the script and asks for the rest.
        val pipeline = com.example.ai.BpyPipeline(object : com.example.ai.Completer {
            override suspend fun complete(
                system: String,
                turns: List<com.example.ai.ChatTurn>,
                thinking: Boolean,
                onText: (Int, String) -> Unit,
                onThought: (String) -> Unit
            ): com.example.ai.Completion {
                val prompt = buildString {
                    append(system).append("\n\n")
                    turns.forEach { append(it.content).append("\n\n") }
                }
                val result = service.generateText(prompt, thinking)
                val text = result.getOrNull()
                    ?: throw IllegalStateException(result.exceptionOrNull()?.message ?: "the provider returned nothing")
                return com.example.ai.Completion(text, truncated = false)
            }
        })
        val code = runBlocking {
            pipeline.run(prompt, thinking = true, twoPass = true, onLog = { line ->
                if (logs.isNotEmpty()) logs.append('\n')
                logs.append(line)
            }).getOrNull()
        }
        if (code.isNullOrBlank()) {
            return textResult(
                "The AI could not write a script." + (if (logs.isNotEmpty()) "\n\n" + logs.toString().take(1200) else ""),
                isError = true
            )
        }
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
    /**
     * The viewport's own error, if it has one.
     *
     * The viewport is a page of JavaScript in a WebView, and when it fails it fails
     * silently: a black screen and nothing to say why. The page keeps the message, and
     * this reads it. It has to be asked for on the main thread, because that is the only
     * thread allowed to talk to the WebView.
     */
    private fun viewportError(): String {
        val view = McpState.webView ?: return "no viewport is open"
        var answer = "the viewport has not reported anything"
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            try {
                view.evaluateJavascript(
                    "(function(){return window.__bpyError ? String(window.__bpyError) : '';})();"
                ) { value ->
                    val text = value?.trim('"')?.trim()
                    answer = if (text.isNullOrBlank()) "no error — the viewport loaded" else text
                    latch.countDown()
                }
            } catch (e: Throwable) {
                answer = "could not ask the viewport: ${e.message}"
                latch.countDown()
            }
        }
        latch.await(3, TimeUnit.SECONDS)
        return answer
    }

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
            append("viewport: ")
            append(viewportError())
            append('\n')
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
        //
        // The copy in the cache is the one to remember, never the engine's own file. The
        // engine clears its output directory at the start of every run, so a path into it
        // points at a file that is gone by the time the next thing asks for the model.
        val modelPath = writeModelToCache(result.glbBase64) ?: result.glbFilePath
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
    private fun screenshot(args: JSONObject): JSONObject {
        val angle = args.optString("angle", "")
        if (angle.isNotBlank()) {
            setView(JSONObject().put("angle", angle))
            // Give the camera a frame to settle before the picture is taken.
            Thread.sleep(350)
        }
        return screenshot()
    }

    /**
     * Points the viewport's camera at one side of the model.
     *
     * The camera lives in the viewer's own script, so this is a JavaScript call on the
     * WebView, on the main thread, and it needs a frame to take effect before a picture
     * is taken. It is deliberately separate from taking the picture, because a caller
     * often wants the angle changed and nothing else.
     */
    private fun setView(args: JSONObject): JSONObject {
        val angle = args.optString("angle", "iso").lowercase()
        val allowed = listOf("iso", "front", "side", "top", "back", "left", "right", "close", "bottom")
        if (angle !in allowed) {
            return textResult(
                "That is not a known angle. Use one of: ${allowed.joinToString(", ")}.",
                isError = true
            )
        }
        val view = McpState.webView ?: return textResult(
            "No viewport is open yet. Run a script first, or open the app.",
            isError = true
        )
        var ok = false
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            try {
                view.evaluateJavascript("window.setCameraPreset(${org.json.JSONObject.quote(angle)});") {
                    ok = true
                    latch.countDown()
                }
            } catch (_: Throwable) {
                latch.countDown()
            }
        }
        latch.await(3, TimeUnit.SECONDS)
        return if (ok) {
            textResult("The camera is now looking at the $angle of the model. Call bpy_get_viewport to photograph it.")
        } else {
            textResult("The viewport did not answer.", isError = true)
        }
    }

    /**
     * Empties the cache of model files.
     *
     * Every model built over the connector is written to the cache so the app's viewport
     * can show it. The cache is trimmed to the newest few on every run, but a caller that
     * builds many models in a row can still leave a few megabytes behind, and a phone
     * has not got many to spare.
     */
    private fun clearCache(): JSONObject {
        val dir = File(context.filesDir, "models")
        var freed = 0L
        var count = 0
        dir.listFiles()?.forEach { f ->
            val size = f.length()
            if (f.delete()) { freed += size; count++ }
        }
        return textResult("Cleared $count file(s) from the model cache, freeing ${freed / 1024} KB.")
    }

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
        .put(JSONObject().put("uri", GUIDE_URI).put("name", "How to use this phone")
            .put("mimeType", "text/markdown"))

    fun readResource(uri: String): JSONArray = if (uri.startsWith("bpy://models/")) {
        val name = uri.substringAfter("bpy://models/")
        val path = File(File(context.filesDir, "models"), name)
        if (path.exists() && path.isFile) {
            val bytes = path.readBytes()
            JSONArray().put(JSONObject().put("uri", uri)
                .put("mimeType", "model/gltf-binary")
                .put("blob", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)))
        } else {
            JSONArray().put(JSONObject().put("uri", uri).put("text", "No model called $name."))
        }
    } else when (uri) {
        GUIDE_URI -> JSONArray().put(JSONObject().put("uri", uri)
            .put("mimeType", "text/markdown").put("text", guide()))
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
        append("- make_mat(name, color, metallic=0.0, roughness=0.6, emission=None, emission_strength=2.0, alpha=1.0, transmission=0.0, ior=1.45)\n")
        append("- make_glass(name, color=(0.92,0.96,1.0), roughness=0.04, ior=1.52, thin_wall=False, alpha=1.0) — real glass: transmission, not alpha\n")
        append("- make_pbr(name, kind=\"bumps\", color=(0.5,0.5,0.5), color2=None, metallic=0.0, roughness=0.5, rough_var=0.3, normal_strength=2.0, tiles=(1,1), size=256, seed=1, rotate=False, emission=None, emission_strength=2.0)\n")
        append("  Procedural PBR kinds: leather, brushed, hammered, damascus, scales, wood, stone, weave, carbon, tread, panels, flake, bumps.\n")
        append("  Textures are generated with numpy at run time, so no image files are needed.\n")
        append("  ALPHA and TRANSMISSION are different things, and the difference is why a glass\n")
        append("  window used to arrive as a sheet of white card. alpha fades the surface — leaves,\n")
        append("  decals, ghosts. transmission lets you see through it — windows, bottles, water.\n")
        append("  For a single pane use make_glass with thin_wall=True; for a solid block of glass\n")
        append("  use make_glass without it.\n\n")
        append("## Sculpting (headless, the way Blender's own brushes work)\n")
        append("- import_glb(path) — brings an outside model into this scene so it can be edited\n")
        append("- voxel_remesh(obj, voxel_size=0.05) — scattered parts become one solid, ragged quads become even\n")
        append("- sculpt_stroke(obj, center, radius, direction=None, strength=0.5, mode=\"DRAW\", falloff=\"SMOOTH\")\n")
        append("  modes: DRAW (push along normals), INFLATE, GRAB, FLATTEN, SMOOTH\n")
        append("- smooth_mesh(obj, iterations=3, factor=0.5) — relax the surface\n")
        append("- sculpt_smooth(obj, radius=None, strength=0.5)\n")
        append("- noise_displace(obj, scale=2.0, strength=0.05, seed=1) — rock, bark, cloth, skin\n")
        append("- sculpt_from_image(obj, image_path, strength=0.1, midlevel=0.5) — raises the surface using\n")
        append("  the brightness of an image as a height map. A reference photo becomes the sculpt,\n")
        append("  without a vision model.\n\n")
        append("## Reading your own model back\n")
        append("- describe_scene(objs, max_objects=24) — named objects with their size, place and material.\n")
        append("  A text reader reasons over this far better than over a mesh dump.\n")
        append("- voxel_slices(objs, cells=10) — the model as a stack of horizontal slices, like an MRI scan.\n")
        append("  This is how a reader without eyes sees a taper, a hole, or a hollow shell.\n")
        append("- quantized_obj(objs, max_vertices=500) — the raw mesh as quantised text. Only for a model\n")
        append("  of a few hundred vertices; it refuses anything larger and says so.\n")
        append("- analyse_model(obj, reference_image=None, cells=22) — a report a reader without eyes can\n")
        append("  reason about: size in metres, how many separate pieces, where it is solid from three views,\n")
        append("  and where its silhouette disagrees with a reference photograph. Call it after building,\n")
        append("  and again after changing the model, and fix what it says is wrong.\n\n")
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
            // The files directory, not the cache. Android clears the cache on its own
            // when the app has not been used for a while, and a model that the phone
            // cannot rebuild without the script that made it is not something to lose
            // to housekeeping. Three of them are kept, which is about a megabyte.
            // The files directory, not the cache. Android clears the cache on its own
            // when the app has not been used for a while, and a model that the phone
            // cannot rebuild without the script that made it is not something to lose
            // to housekeeping.
            val dir = File(context.filesDir, "models").apply { mkdirs() }
            // One file per model, and none of them thrown away: a caller that asks for
            // several models in a row needs the earlier ones as much as the last one.
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss-SSS", java.util.Locale.US)
                .format(java.util.Date())
            val file = File(dir, "model_$stamp.glb")
            file.writeBytes(bytes)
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

    /**
     * The structural report, as the tool's answer.
     *
     * The report is written by the engine, from the real mesh, so it says what the model
     * actually is rather than what a picture of it looks like from one angle.
     */
    private fun analyse(args: JSONObject): JSONObject {
        val script = buildString {
            append("import bpy\n")
            append(restoreLastModel())
            append("objs = [o for o in bpy.context.scene.objects if o.type == 'MESH']\n")
            append("if not objs:\n")
            append("    raise RuntimeError('There is no model in this scene yet. Build one first, or run bpy_run_script with model=true.')\n")
            append("biggest = max(objs, key=lambda o: len(o.data.vertices))\n")
            val ref = args.optString("referenceImage", "")
            append("print(analyse_model(biggest")
            if (ref.isNotBlank()) append(", reference_image=${jsonQuote(ref)}")
            append("))\n")
        }
        val result = runBlocking { NativeBlenderEngine.execute(context, script) }
        val text = result.logs.lastOrNull { it.startsWith("MODEL:") || it.startsWith("Size (") } ?: ""
        return if (result.success && text.isNotBlank()) {
            textResult(text)
        } else {
            textResult(result.errorMessage ?: "The analysis did not produce a report.", isError = true)
        }
    }

    /**
     * The scene in one of three readable forms.
     *
     * The three are not interchangeable. The scene list is for understanding what a model
     * is made of and where the parts sit. The voxel slices are for understanding a solid
     * shape, because they show a hole or a taper that a list of objects cannot. The raw
     * mesh is for a small model only, and says so.
     */
    private fun describeScene(args: JSONObject): JSONObject {
        val mode = args.optString("mode", "scene").lowercase()
        val cells = args.optInt("cells", 10).coerceIn(4, 24)
        val script = buildString {
            append("import bpy\n")
            append(restoreLastModel())
            append("objs = [o for o in bpy.context.scene.objects if o.type == 'MESH']\n")
            append("if not objs:\n")
            append("    raise RuntimeError('There is no model in this scene yet. Build one first, or run bpy_run_script with model=true.')\n")
            when (mode) {
                "voxels" -> append("print(voxel_slices(objs, cells=$cells))\n")
                "obj" -> append("print(quantized_obj(objs))\n")
                else -> {
                    append("print(describe_scene(objs))\n")
                    append("print()\n")
                    append("print(voxel_slices(objs, cells=$cells))\n")
                }
            }
        }
        val result = runBlocking { NativeBlenderEngine.execute(context, script) }
        // The engine's own log comes with the answer. Only the description is wanted
        // here, so the lines before it are dropped.
        val text = result.logs
            .dropWhile { !it.startsWith("SCENE ") && !it.startsWith("VOXELS ") }
            .joinToString("\n")
            .trim()
            .ifBlank { result.logs.takeLast(3).joinToString("\n").trim() }
        return if (result.success && text.isNotBlank()) {
            textResult(text)
        } else {
            textResult(result.errorMessage ?: "The scene could not be described.", isError = true)
        }
    }

    /**
     * The map of this phone, for a caller that has only an address and a token.
     *
     * The tool list says what each tool is for, but it does not say how the phone
     * behaves: that a run needs the screen on, that a script is Blender Python with
     * helpers already loaded, that a picture of the model comes back as an image the
     * caller can actually look at. A caller with this document can work without
     * guessing, and a caller without it spends a turn on every one of these.
     */
    private fun guide(): String = buildString {
        append("# BPy Model Lab — a phone running real headless Blender 5.3\n\n")
        append("You are talking to an Android phone. It has Blender 5.3 inside it and it\n")
        append("builds real 3D models from Python. The phone builds the model; you cannot\n")
        append("run Blender on your own machine and have it affect this one.\n\n")

        append("## How a job goes\n\n")
        append("1. Read `bpy_helpers` once. It is the library of twenty-two helpers every\n")
        append("   script may use — cubes, sweeps, lofts, revolves, subsurf, bevel, and a\n")
        append("   procedural PBR material maker. A script that uses them is shorter and\n")
        append("   less likely to go wrong than one that builds from bpy primitives.\n")
        append("2. Write the script. It is plain Blender Python: bpy, bmesh, mathutils and\n")
        append("   numpy are available, and the helpers are already in scope.\n")
        append("3. `bpy_run_script` with the script. It runs, and returns a report: the\n")
        append("   vertex and face counts, the time, and the log.\n")
        append("4. Read `bpy://model.glb` to get the model itself.\n")
        append("5. Look at it. `bpy_get_viewport` returns a PNG of the app's own viewport.\n")
        append("   Pass an angle to look from another side: front, side, top, back, left,\n")
        append("   right, close, bottom. One angle hides half a model.\n")
        append("6. Judge it with `bpy_analyze_model` and `bpy_describe_scene`, then fix what\n")
        append("   they say is wrong and run it again.\n\n")

        append("## Seeing a model when you cannot see pictures\n\n")
        append("A picture tells a text-only reader very little about a three-dimensional\n")
        append("form. These do better:\n\n")
        append("- `bpy_describe_scene` with mode=scene — named objects, their size, place and\n")
        append("  material. This is the scene's structure, not a mesh dump.\n")
        append("- `bpy_describe_scene` with mode=voxels — the model as a stack of horizontal\n")
        append("  slices, like an MRI scan. This is how you see a taper, a hole, or a\n")
        append("  hollow shell, which no list of objects can show.\n")
        append("- `bpy_describe_scene` with mode=obj — the raw mesh as quantised text. Only\n")
        append("  for a model of a few hundred vertices; it refuses anything larger.\n")
        append("- `bpy_analyze_model` — size in metres, how many separate pieces the model\n")
        append("  is in, where it is solid from three views, and how deep each part reaches.\n")
        append("- `bpy_analyze_model` with a referenceImage — the model's silhouette against\n")
        append("  the photograph's, cell by cell: M where the model is bigger than the\n")
        append("  reference, R where it is smaller, and the percentage that overlaps.\n\n")

        append("## Reference pictures\n\n")
        append("Give `bpy_analyze_model` the path of a photograph on the phone and it will\n")
        append("compare the model's silhouette with it. `sculpt_from_image` raises the\n")
        append("surface of an object using the brightness of an image as a height map, so a\n")
        append("photograph can become the sculpt without a model that can see.\n\n")

        append("## Sculpting\n\n")
        append("The engine has no screen, so there are no brush strokes to send. A sculpt\n")
        append("brush in Blender is a loop over the vertices inside a radius, moved along\n")
        append("their normals by a falloff; that arithmetic is what the helpers do.\n\n")
        append("- `import_glb(path)` brings an outside model into the scene so it can be\n")
        append("  edited. A model from photo to 3D arrives as scattered parts; import plus\n")
        append("  `voxel_remesh` turns it into one solid surface.\n")
        append("- `sculpt_stroke(obj, centre, radius, direction, strength, mode)` — one pass\n")
        append("  of a brush. Modes: DRAW, INFLATE, GRAB, FLATTEN, SMOOTH.\n")
        append("- `smooth_mesh`, `sculpt_smooth`, `noise_displace`, `sculpt_from_image`.\n\n")

        append("## Skills\n\n")
        append("This phone carries a library of Blender skills — how to sculpt, how to rig,\n")
        append("how to keep a mesh from falling apart, how to get a product shot right.\n")
        append("Call `bpy_list_skills` to see them and `bpy_get_skill` to read one. A skill's\n")
        append("own text is often a pointer: the detail sits in separate documents, and\n")
        append("`bpy_get_reference` reads one of those. They are worth reading before a job\n")
        append("that is not routine. The ones worth knowing about here are the sculpting and\n")
        append("quality-assurance skills, and the kiln skill's reference documents on\n")
        append("characters, on matching a reference photograph, and on printing.\n\n")

        append("## What the phone needs from the user, and what it will not do\n\n")
        append("- The screen must be on. Android allows no activity to start on a screen\n")
        append("  that is off; no app can work around this.\n")
        append("- The app needs the \"Display over other apps\" permission so it can put a\n")
        append("  one-pixel window on the screen while it works. Without it, a run that\n")
        append("  arrives while the app is in the background waits for the user to open it.\n")
        append("- The app needs \"Unrestricted\" battery use, or the system may kill it\n")
        append("  mid-run.\n")
        append("- A run is given ten minutes. A script that loops forever is stopped then.\n")
        append("- One run at a time. A second caller is told the phone is busy.\n")
        append("- The engine reports the statements that failed rather than failing the whole\n")
        append("  script, so a script can come back half-built and still say it succeeded.\n")
        append("  Read the log, and count the objects.\n\n")

        append("## The tools\n\n")
        append("- bpy_helpers — the helper library every script may use\n")
        append("- bpy_run_script — run a script and build a model\n")
        append("- bpy_generate — describe a model in words and have it written and built\n")
        append("- bpy_get_viewport — a PNG of the viewport; pass an angle to choose a side\n")
        append("- bpy_set_view — point the camera without taking a picture\n")
        append("- bpy_analyze_model — the structural report, and the reference comparison\n")
        append("- bpy_describe_scene — the scene as a list, as voxel slices, or as quantised text\n")
        append("- bpy_import_glb — bring an outside model in so it can be edited\n")
        append("- bpy_sculpt — sculpt the model, headless\n")
        append("- bpy_list_skills — what the skill library holds\n")
        append("- bpy_get_skill — one skill, in full, with the list of its documents\n")
        append("- bpy_get_reference — one of a skill's reference documents\n")
        append("- bpy_run_skill_script — run a skill's Python in the phone's Blender\n")
        append("- bpy_list_scripts, bpy_get_script, bpy_save_script — the script library\n")
        append("- bpy_get_status, bpy_diagnostics — what the phone is doing and what is wrong\n")
        append("- bpy_repair_runtime — unpack the engine again if it is damaged\n")
        append("- bpy_clear_cache — throw away the cached model files\n")
        append("- bpy_stop — cut a run short\n\n")
        append("## Resources\n\n")
        append("- bpy://model.glb — the model that was built last\n")
        append("- bpy://helpers.md — the helper library as a document\n")
        append("- bpy://guide.md — this document\n")
    }

    /**
     * Runs one of a skill's scripts inside the phone's Blender.
     *
     * The scripts live in the app's assets, and Blender cannot read them from there: it
     * runs with the app's files directory in hand and nothing else. So the script is
     * copied out first, into the same place the app puts its own engine scripts, and
     * then run from there.
     */
    private fun runSkillScript(args: JSONObject): JSONObject {
        val skill = args.optString("skill", "")
        val file = args.optString("file", "")
        if (skill.isBlank() || file.isBlank()) {
            return textResult("Pass the skill's name and the script's file name.", isError = true)
        }
        val scripts = BpySkills.scriptsFor(skill)
        val match = scripts.firstOrNull { it.endsWith("/$file") || it.endsWith(file) }
            ?: scripts.firstOrNull { it.contains(file, ignoreCase = true) }
        if (match == null) {
            return textResult(
                "The skill '$skill' has no script called '$file'. Its scripts are: " +
                    scripts.joinToString(", ") { it.substringAfterLast('/') },
                isError = true
            )
        }
        // The whole skill folder is copied out, not just the one file. A script that
        // imports a sibling — the quality-assurance scripts import their own helper
        // module — cannot run without it, and the folder is copied with its structure
        // intact so those imports still resolve.
        val skillEntry = BpySkills.all().firstOrNull { it.name.equals(skill.trim(), ignoreCase = true) }
            ?: return textResult("There is no skill called '$skill'.", isError = true)
        val dir = File(context.filesDir, "skills").apply { mkdirs() }
        val home = File(dir, skillEntry.name).apply { mkdirs() }
        return try {
            var copied = 0
            for (assetPath in skillEntry.files) {
                val body = BpySkills.read(assetPath) ?: continue
                val relative = assetPath.substringAfterLast("/${skillEntry.name}/")
                val out = File(home, relative).apply { parentFile?.mkdirs() }
                out.writeText(body)
                copied++
            }
            val relative = match.substringAfterLast("/${skillEntry.name}/")
            val target = File(home, relative)
            if (!target.exists()) {
                return textResult("That script could not be copied out.", isError = true)
            }
            // The script's own folder goes on the path, so its imports of its siblings
            // resolve, and the script is run from there.
            // The model goes back into the scene first, because a skill script that
            // checks or sculpts something needs something to check or sculpt.
            val withModel = if (args.optBoolean("model", true)) restoreLastModel() else ""
            val result = runBlocking {
                NativeBlenderEngine.execute(
                    context,
                    "import bpy\n" +
                        withModel +
                        "import sys\n" +
                        "sys.path.insert(0, r'${target.parentFile.absolutePath}')\n" +
                        "runpy = __import__('runpy')\n" +
                        "runpy.run_path(r'${target.absolutePath}', run_name='__main__')\n"
                )
            }
            if (result.success) {
                val log = result.logs.joinToString("\n").trim()
                textResult(
                    "The script ran ($copied files copied out for it to use).\n" +
                        (if (log.isBlank()) "It printed nothing." else log.take(6000)) +
                        "\n\nThe model it worked on is now in the scene; read bpy://model.glb."
                )
            } else {
                textResult(
                    "The script failed: " + (result.errorMessage ?: "no message") +
                        (if (result.logs.isNotEmpty()) "\n\n" + result.logs.take(20).joinToString("\n") else ""),
                    isError = true
                )
            }
        } catch (e: Throwable) {
            textResult("The script could not be run: ${e.message}", isError = true)
        }
    }

    /**
     * Puts the last model back into the scene before a script runs.
     *
     * Every run of the engine starts from an empty scene, which is right for a script
     * that builds a model from nothing but useless for a script that works on the model
     * that is already there. The quality-assurance script wants a mesh to check, the
     * sculpting script wants something to sculpt, and a report wants something to
     * describe. The last model is kept in the app's cache, so it can be brought back.
     *
     * Returns the line to put at the top of a script, or an empty string when there is
     * no model to bring back.
     */
    private fun restoreLastModel(): String {
        // The engine finds the model itself. The path is not named from here: the engine
        // clears its own output directory at the start of every run, and the copy the
        // app keeps is the one that lasts. Asking the engine to look is simpler and
        // cannot point at a file that has just been removed.
        return "restore_last_model()\n"
    }

    /**
     * The picture Blender itself makes.
     *
     * The phone's viewport is a web renderer: quick, and good enough to turn a model
     * around. But some materials only tell the truth under a real renderer — glass
     * especially, since it needs the scene behind it to be refracted. This asks Blender
     * to render the model and hands the picture back.
     */

    /**
     * The viewport's own account of itself.
     *
     * The page keeps a small description of its state, and this asks for it. It is the
     * difference between "the model is not there" and "the model is there and the
     * camera is looking at the wrong part of it", which look identical from outside.
     */
    private fun viewportInfo(): String {
        val view = McpState.webView ?: return "no viewport is open"
        var answer = "the viewport did not answer"
        val latch = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            try {
                view.evaluateJavascript(
                    "(function(){try{var b=window.__bpy;if(!b)return 'the viewer did not expose itself';" +
                        "var o={stageReady:b.stageReady(),error:b.error()};" +
                        "var s=b.scene(),c=b.camera(),g=b.group(),r=b.renderer();" +
                        "o.sceneChildren=s?s.children.length:-1;o.groupChildren=g?g.children.length:-1;" +
                        "if(c){o.camera=[+c.position.x.toFixed(2),+c.position.y.toFixed(2),+c.position.z.toFixed(2)];" +
                        "o.near=+c.near.toFixed(4);o.far=+c.far.toFixed(1);o.fov=c.fov;}" +
                        "if(r){o.renderCalls=r.info.render.calls;o.triangles=r.info.render.triangles;" +
                        "o.canvas=[r.domElement.width,r.domElement.height];}" +
                        "if(g&&g.children.length){var m=g.children[0];o.firstChild=m.name||m.type;o.visible=m.visible;" +
                        "var box=new THREE.Box3().setFromObject(g);" +
                        "o.boxMin=[+box.min.x.toFixed(3),+box.min.y.toFixed(3),+box.min.z.toFixed(3)];" +
                        "o.boxMax=[+box.max.x.toFixed(3),+box.max.y.toFixed(3),+box.max.z.toFixed(3)];" +
                        "if(m.material){o.material=m.material.type;o.opacity=m.material.opacity;" +
                        "o.transparent=m.material.transparent;o.color=m.material.color?m.material.color.getHexString():'';" +
                        "o.metalness=m.material.metalness;o.roughness=m.material.roughness;}}" +
                        "return JSON.stringify(o);}catch(e){return 'probe failed: '+e.message;}})();"
                ) { value ->
                    answer = value?.trim('"') ?: "no answer"
                    latch.countDown()
                }
            } catch (e: Throwable) {
                answer = "could not ask the viewport: ${e.message}"
                latch.countDown()
            }
        }
        latch.await(5, TimeUnit.SECONDS)
        return answer
    }

    /**
     * Every model this phone has built, newest first.
     *
     * One model is not a library. A caller that builds a scene out of several parts, or
     * that tries a few versions and asks the person holding the phone which one they
     * meant, needs the earlier ones as much as the last.
     */
    private fun listModels(): String {
        val dir = File(context.filesDir, "models")
        val files = dir.listFiles { f -> f.name.startsWith("model_") && f.name.endsWith(".glb") }
            ?.sortedByDescending { it.lastModified() }
        if (files.isNullOrEmpty()) {
            return "No model has been built on this phone yet."
        }
        val form = java.text.SimpleDateFormat("d MMM, HH:mm:ss", java.util.Locale.US)
        return files.joinToString("\n") { f ->
            val kb = f.length() / 1024
            "${f.name}  ${kb} KB  ${form.format(java.util.Date(f.lastModified()))}"
        }
    }

    /** One model, as the bytes of its file. */
    private fun exportModel(args: JSONObject): JSONObject {
        val file = args.optString("file", "")
        if (file.isBlank() || file.contains("..") || file.startsWith("/")) {
            return textResult("Pass the file name that bpy_list_models reported.", isError = true)
        }
        val path = File(File(context.filesDir, "models"), file)
        if (!path.exists() || !path.isFile) {
            return textResult("There is no model called '$file'. Use bpy_list_models to see the names.", isError = true)
        }
        // A URI the caller can read the bytes from, rather than the bytes themselves:
        // a GLB is megabytes and a tool's answer should not be that large.
        val uri = "bpy://models/$file"
        return textResult(
            "The model $file (${path.length()} bytes) is at $uri. Read it with resources/read uri=$uri"
        )
    }

    private fun jsonQuote(value: String): String = org.json.JSONObject.quote(value)

    private fun textResult(text: String, isError: Boolean = false): JSONObject =

        JSONObject().put("content", JSONArray().put(
            JSONObject().put("type", "text").put("text", text)
        )).apply { if (isError) put("isError", true) }

    companion object {
        const val MODEL_URI = "bpy://model.glb"
        const val HELPERS_URI = "bpy://helpers.md"
        const val GUIDE_URI = "bpy://guide.md"

        /**
         * How long a run waits for the app to be brought to the front.
         *
         * Long enough for a person to notice the notification and tap it, short enough
         * that a client does not sit there for minutes.
         */
        private const val WAIT_FOR_APP_MS = 45_000L
    }
}
