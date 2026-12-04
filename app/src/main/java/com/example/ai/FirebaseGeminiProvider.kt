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

    override suspend fun generateText(prompt: String, enableHighThinking: Boolean): Result<String> {
        return delegate.generateText(prompt, enableHighThinking)
    }

    override suspend fun generateBpyScriptWithStreaming(
        prompt: String,
        enableHighThinking: Boolean,
        useTwoPass: Boolean,
        onLog: (String) -> Unit,
        onScriptText: ((String) -> Unit)? = null
    ): Result<String> {
        return delegate.generateBpyScriptWithStreaming(
            prompt, enableHighThinking, useTwoPass, onLog, onScriptText
        )
    }

    override suspend fun repairBpyScript(
        request: String,
        code: String,
        problems: List<String>,
        enableHighThinking: Boolean,
        onLog: (String) -> Unit
    ): Result<String> {
        return delegate.repairBpyScript(request, code, problems, enableHighThinking, onLog)
    }
}
