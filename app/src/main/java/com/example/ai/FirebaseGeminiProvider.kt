package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException

/**
 * Gemini provider backed by Google Firebase AI Logic.
 * This is the original implementation — kept as the default provider.
 * No explicit API key required: Firebase App Check + AI Studio runtime injection.
 */
class FirebaseGeminiProvider : AiService {

    private val TAG = "FirebaseGeminiProvider"

    override val displayName: String = "Gemini (Firebase)"
    override val isAvailable: Boolean = true

    private val thinkingModel by lazy {
        try {
            Firebase.ai.generativeModel(
                modelName = "gemini-4-argon",
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.HIGH
                    }
                }
            )
        } catch (e: Exception) {
            Log.w(TAG, "Firebase thinking model init fallback: ${e.message}")
            null
        }
    }

    private val flashModel by lazy {
        try {
            Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
        } catch (e: Exception) {
            Log.w(TAG, "Firebase flash model init fallback: ${e.message}")
            null
        }
    }

    override suspend fun generateBpyScript(
        prompt: String,
        enableHighThinking: Boolean
    ): Result<String> = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val fullPrompt = "${BPY_SYSTEM_PROMPT}\n\nUser request: $prompt"

        try {
            val responseText = withTimeout(40_000L) {
                if (enableHighThinking && thinkingModel != null) {
                    thinkingModel?.generateContent(fullPrompt)?.text
                } else if (flashModel != null) {
                    flashModel?.generateContent(fullPrompt)?.text
                } else {
                    null
                }
            }

            if (!responseText.isNullOrBlank()) {
                Result.success(extractPythonCode(responseText))
            } else {
                Result.success(OfflineBpyGenerator.generate(prompt))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI generation notice, using procedural generator: ${e.message}")
            Result.success(OfflineBpyGenerator.generate(prompt))
        }
    }

    private fun extractPythonCode(text: String): String {
        val codeFenceRegex = Regex("```(?:python|py)?\\s*([\\s\\S]*?)```")
        val match = codeFenceRegex.find(text)
        return if (match != null) match.groupValues[1].trim() else text.trim()
    }
}