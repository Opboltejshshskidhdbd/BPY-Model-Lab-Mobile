package com.example.ai

import kotlinx.coroutines.delay
import kotlin.coroutines.cancellation.CancellationException

internal data class ChatTurn(val role: String, val content: String) // role: "user" or "assistant"

internal class Completion(val text: String, val truncated: Boolean)

/** One streaming model call. Each provider implements only this. */
internal interface Completer {
    /**
     * @param onText   the answer so far: how many characters, and the text itself.
     *                The text is what lets the editor show the script while it is
     *                being written, which is the only sign that a slow model is
     *                getting somewhere.
     * @param onThought real reasoning text the provider returned (never invented by the app)
     */
    suspend fun complete(
        system: String,
        turns: List<ChatTurn>,
        thinking: Boolean,
        onText: (Int, String) -> Unit,
        onThought: (String) -> Unit
    ): Completion
}

/**
 * The one generation flow shared by every provider:
 * plan (optional) -> script -> continue if cut off -> re-format if line breaks were lost.
 *
 * Log lines starting with "~" are live status lines: the UI replaces the previous "~" line
 * instead of adding a new one, so progress does not flood the list.
 */
internal class BpyPipeline(private val completer: Completer) {
    private val builder = BpyPromptBuilder()

    suspend fun run(
        userPrompt: String,
        thinking: Boolean,
        twoPass: Boolean,
        onLog: (String) -> Unit,
        /**
         * The script as the model writes it.
         *
         * Only the script pass reports here. The planning pass has a shape of its own,
         * and putting that in the editor would replace the script the person is reading
         * with a list of parts.
         */
        onScriptText: ((String) -> Unit)? = null
    ): Result<String> {
        return try {
            var planJson: String? = null
            if (twoPass) {
                onLog("📋 Step 1/2: designing the parts plan")
                val plan = call(
                    BpyPlanSchema.SYSTEM_PROMPT,
                    listOf(ChatTurn("user", builder.buildPlanPrompt(userPrompt))),
                    thinking, "Planning", onLog
                )
                planJson = ScriptSanitizer.extractJsonObject(plan.text)
                if (planJson == null) {
                    onLog("⚠️ The plan was not valid JSON, so the script is written straight from your prompt")
                } else {
                    val groups = try {
                        org.json.JSONObject(planJson).optJSONArray("groups")?.length() ?: 0
                    } catch (_: Exception) {
                        0
                    }
                    onLog("✅ Plan ready ($groups groups)")
                }
            }

            onLog(if (twoPass) "🧱 Step 2/2: writing the Blender script" else "🧱 Writing the Blender script")
            val scriptUser = ChatTurn("user", builder.buildScriptPrompt(userPrompt, planJson))
            val code = writeAndCheck(listOf(scriptUser), thinking, "Writing script", onLog, onScriptText)
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onLog("❌ ${e.message}")
            Result.failure(e)
        }
    }


    /** Calls the model, cleans the answer, continues it if it was cut off, re-formats it if line breaks were lost. */
    private suspend fun writeAndCheck(
        turns: List<ChatTurn>,
        thinking: Boolean,
        label: String,
        onLog: (String) -> Unit,
        onScriptText: ((String) -> Unit)? = null
    ): String {
        var completion = call(BPY_SYSTEM_PROMPT, turns, thinking, label, onLog, onScriptText)
        var code = ScriptSanitizer.clean(completion.text)

        var part = 0
        while (part < MAX_CONTINUATIONS && (completion.truncated || ScriptSanitizer.inspect(code).incomplete)) {
            part++
            onLog("✂️ The output was cut off, asking the model to continue (part ${part + 1})")
            completion = call(
                BPY_SYSTEM_PROMPT,
                turns + listOf(ChatTurn("assistant", code), ChatTurn("user", CONTINUE_PROMPT)),
                false, "Continuing", onLog
            )
            code = ScriptSanitizer.stitch(code, completion.text)
        }

        var report = ScriptSanitizer.inspect(code)
        if (report.brokenLines) {
            onLog("🧹 Line breaks were lost, asking the model to re-format the script")
            val fixed = call(
                BPY_SYSTEM_PROMPT,
                listOf(ChatTurn("user", REFORMAT_PROMPT + "\n\n" + code)),
                false, "Re-formatting", onLog
            )
            val fixedCode = ScriptSanitizer.clean(fixed.text)
            if (!ScriptSanitizer.inspect(fixedCode).brokenLines) {
                code = fixedCode
                report = ScriptSanitizer.inspect(code)
            }
        }

        if (code.isBlank()) throw IllegalStateException("The model returned no script.")
        val lines = code.lines().count { it.isNotBlank() }
        if (report.ok) {
            onLog("✅ Script ready ($lines lines)")
        } else {
            onLog("⚠️ Script has $lines lines but may have problems: ${report.problems.joinToString("; ")}")
        }
        return code
    }

    /** Fixes a script that ran with errors in Blender. */
    suspend fun repair(
        request: String,
        code: String,
        problems: List<String>,
        thinking: Boolean,
        onLog: (String) -> Unit
    ): Result<String> {
        return try {
            onLog("🔧 Asking the model to fix " + problems.size + " error(s)")
            val prompt = StringBuilder()
            prompt.append("The Blender script below ran, but these statements failed and were skipped, ")
            prompt.append("so parts of the model are missing or wrong.\n\n")
            prompt.append("ORIGINAL REQUEST\n").append(request).append("\n\n")
            prompt.append("ERRORS (line numbers refer to the script below)\n")
            for (p in problems) prompt.append("- ").append(p).append("\n")
            prompt.append("\nTYPICAL CAUSES\n").append(REPAIR_HINTS).append("\n\n")
            prompt.append("SCRIPT\n").append(code).append("\n\n")
            prompt.append("Return the COMPLETE corrected script (not a diff). Fix every error, keep everything that already works, ")
            prompt.append("and keep the same design. Output only Python code.")
            Result.success(writeAndCheck(listOf(ChatTurn("user", prompt.toString())), thinking, "Repairing", onLog))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onLog("❌ " + e.message)
            Result.failure(e)
        }
    }

    private suspend fun call(
        system: String,
        turns: List<ChatTurn>,
        thinking: Boolean,
        label: String,
        onLog: (String) -> Unit,
        onScriptText: ((String) -> Unit)? = null
    ): Completion {
        val started = System.currentTimeMillis()
        var lastStatus = 0L
        val thoughtBuffer = StringBuilder()

        fun flushThoughts(force: Boolean) {
            while (true) {
                val cut = thoughtBuffer.indexOf("\n\n")
                if (cut < 0) break
                val paragraph = thoughtBuffer.substring(0, cut).trim()
                thoughtBuffer.delete(0, cut + 2)
                if (paragraph.isNotEmpty()) onLog("💭 " + paragraph.take(400))
            }
            if (force && thoughtBuffer.isNotBlank()) {
                onLog("💭 " + thoughtBuffer.toString().trim().take(400))
                thoughtBuffer.clear()
            }
        }

        var attempt = 0
        var outcome: Completion? = null
        while (outcome == null) {
            try {
                outcome = completer.complete(
                    system, turns, thinking,
                    onText = { chars, answer ->
                        // The answer goes out as it arrives, so the editor can show the
                        // script being written. A model that takes twenty minutes
                        // otherwise shows nothing but a character count.
                        onScriptText?.invoke(answer)
                        val now = System.currentTimeMillis()
                        if (now - lastStatus > 400) {
                            lastStatus = now
                            onLog("~⏳ $label: $chars characters, ${(now - started) / 1000}s")
                        }
                    },
                    onThought = { chunk ->
                        thoughtBuffer.append(chunk)
                        flushThoughts(false)
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val retryable = e is java.io.IOException || (e is HttpFailure && (e.code == 429 || e.code >= 500))
                attempt++
                if (!retryable || attempt >= MAX_NETWORK_TRIES) throw e
                onLog("🌐 Connection problem (" + (e.message ?: e.javaClass.simpleName).take(80) + "), retrying " +
                    attempt + "/" + (MAX_NETWORK_TRIES - 1))
                thoughtBuffer.clear()
                delay(2000L * attempt)
            }
        }
        val result: Completion = outcome
        flushThoughts(true)
        onLog("~✔ $label done in ${(System.currentTimeMillis() - started) / 1000}s")
        if (result.text.isBlank()) {
            throw IllegalStateException("The model returned an empty answer during: $label")
        }
        return result
    }

    private companion object {
        const val MAX_CONTINUATIONS = 3
        const val MAX_NETWORK_TRIES = 3

        const val CONTINUE_PROMPT =
            "Your script was cut off. Continue it from exactly where it stopped. " +
                "Output only the remaining Python lines (no Markdown, no explanation), " +
                "do not repeat lines you already wrote, keep the same indentation and style, " +
                "and finish with the print() summary."

        const val REPAIR_HINTS =
            "Vector(x, y, z) must be Vector((x, y, z)). A mesh has polygons, not faces. " +
                "Helpers such as cube(), cylinder(), loft() and parametric_profile() return finished objects: " +
                "never call a variable that holds an object like a function, never reuse a helper name or an object " +
                "variable name for something else, and never assign anything to obj.data. Do not use edit mode or " +
                "bpy.ops.object.select_all/delete/mode_set. Materials go in the mat argument. Helpers never take a bmesh. " +
                "Define every variable before the line that uses it and spell it exactly the same everywhere."

        const val REFORMAT_PROMPT =
            "The Python script below lost its line breaks. Output the same script, unchanged in behaviour, " +
                "with one statement per line, 4-space indentation and blank lines between sections. " +
                "Output only the Python code."
    }
}

/** Shared AiService behaviour; each provider only supplies a Completer. */
internal open class PipelineAiService(
    override val displayName: String,
    private val completer: Completer,
    private val configured: () -> Boolean = { true }
) : AiService {
    override val isAvailable: Boolean get() = configured()
    private val pipeline = BpyPipeline(completer)

    override suspend fun generateBpyScript(prompt: String, enableHighThinking: Boolean): Result<String> =
        pipeline.run(prompt, enableHighThinking, twoPass = false, onLog = {})

    override suspend fun generateText(prompt: String, enableHighThinking: Boolean): Result<String> {
        return try {
            val out = completer.complete(
                "You are a helpful assistant. Reply with plain text only, no Markdown.",
                listOf(ChatTurn("user", prompt)), false, { _, _ -> }, {}
            )
            if (out.text.isBlank()) Result.failure(IllegalStateException("Empty response"))
            else Result.success(out.text.trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun generateBpyScriptWithStreaming(
        prompt: String,
        enableHighThinking: Boolean,
        useTwoPass: Boolean,
        onLog: (String) -> Unit,
        onScriptText: ((String) -> Unit)?
    ): Result<String> = pipeline.run(prompt, enableHighThinking, useTwoPass, onLog, onScriptText)

    override suspend fun repairBpyScript(
        request: String,
        code: String,
        problems: List<String>,
        enableHighThinking: Boolean,
        onLog: (String) -> Unit
    ): Result<String> = pipeline.repair(request, code, problems, enableHighThinking, onLog)
}
