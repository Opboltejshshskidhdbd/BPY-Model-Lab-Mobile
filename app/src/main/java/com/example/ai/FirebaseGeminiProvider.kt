package com.example.ai

/**
 * The original Gemini-through-Firebase generator (GeminiAiService), unchanged,
 * exposed through the common AiService interface.
 */
class FirebaseGeminiProvider : AiService {
    private val delegate = GeminiAiService()

    override val displayName: String = AiProvider.GEMINI_FIREBASE.displayName
    override val isAvailable: Boolean = true

    override suspend fun generateBpyScript(prompt: String, enableHighThinking: Boolean): Result<String> {
        return delegate.generateBpyScript(prompt, enableHighThinking)
    }
}
