package com.example.ai

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.FinishReason
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Gemini through the developer's Firebase project.
 *
 * The generation flow (plan -> script -> continue if cut off -> re-format) is the shared
 * BpyPipeline; this file only talks to the Firebase AI SDK.
 *
 * Changes from the old version:
 *  - the JSON / code-fence regexes had four backslashes in the source, so they never matched:
 *    pass 1 was always "invalid JSON" and fenced code was never cleaned (fixed in ScriptSanitizer)
 *  - no output limit was set, so long scripts were cut off (now 32k tokens, with continuation)
 *  - the "thinking" log printed the first 100 characters of every output chunk; it now shows only
 *    the model's real thought summaries (includeThoughts)
 *  - the system prompt was pasted into the user message; it is now a real system instruction
 *  - errors were swallowed and replaced by a template model; they are now reported
 */
internal class GeminiAiService : PipelineAiService(
    AiProvider.GEMINI_FIREBASE.displayName,
    FirebaseCompleter()
)

private const val MODEL_THINKING = "gemini-4-argon"
private const val MODEL_FLASH = "gemini-3.8-flash"

private class FirebaseCompleter : Completer {
    override suspend fun complete(
        system: String,
        turns: List<ChatTurn>,
        thinking: Boolean,
        onText: (Int, String) -> Unit,
        onThought: (String) -> Unit
    ): Completion = withContext(Dispatchers.IO) {
        val model = Firebase.ai.generativeModel(
            modelName = if (thinking) MODEL_THINKING else MODEL_FLASH,
            generationConfig = generationConfig {
                maxOutputTokens = MAX_OUTPUT_TOKENS
                if (thinking) {
                    thinkingConfig = com.google.firebase.ai.type.thinkingConfig {
                        thinkingLevel = ThinkingLevel.HIGH
                        includeThoughts = true
                    }
                }
            },
            systemInstruction = content { text(system) }
        )
        val contents = turns.map { turn ->
            content(role = if (turn.role == "assistant") "model" else "user") { text(turn.content) }
        }

        val text = StringBuilder()
        var truncated = false
        model.generateContentStream(contents).collect { chunk ->
            val thought = chunk.thoughtSummary
            if (!thought.isNullOrEmpty()) onThought(thought)
            val piece = chunk.text
            if (!piece.isNullOrEmpty()) {
                text.append(piece)
                onText(text.length, text.toString())
            }
            if (chunk.candidates.firstOrNull()?.finishReason == FinishReason.MAX_TOKENS) truncated = true
        }
        Completion(text.toString(), truncated)
    }
}
