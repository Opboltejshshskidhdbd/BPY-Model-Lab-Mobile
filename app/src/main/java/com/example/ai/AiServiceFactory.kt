package com.example.ai

/** Hands out the AiService for the provider chosen in the app. */
object AiServiceFactory {
    private val firebase by lazy { FirebaseGeminiProvider() }
    private val geminiDirect by lazy { GeminiDirectService() }
    private val openAi by lazy { OpenAiCompatibleService(AiProvider.OPENAI) }
    private val anthropic by lazy { AnthropicService() }
    private val freeLlm by lazy { OpenAiCompatibleService(AiProvider.FREE_LLM_API) }
    private val customOpenAi by lazy { OpenAiCompatibleService(AiProvider.CUSTOM_OPENAI) }
    private val offline by lazy { OfflineService() }

    fun getService(provider: AiProvider): AiService {
        return when (provider) {
            AiProvider.GEMINI_FIREBASE -> firebase
            AiProvider.GEMINI_DIRECT -> geminiDirect
            AiProvider.OPENAI -> openAi
            AiProvider.ANTHROPIC -> anthropic
            AiProvider.FREE_LLM_API -> freeLlm
            AiProvider.CUSTOM_OPENAI -> customOpenAi
            AiProvider.OFFLINE -> offline
            AiProvider.AUTO -> resolveAuto()
        }
    }

    /** First provider that has an API key saved in the app; otherwise the original Firebase Gemini. */
    private fun resolveAuto(): AiService {
        val order = listOf(
            AiProvider.OPENAI,
            AiProvider.ANTHROPIC,
            AiProvider.GEMINI_DIRECT,
            AiProvider.FREE_LLM_API,
            AiProvider.CUSTOM_OPENAI
        )
        for (candidate in order) {
            if (AiSettings.apiKey(candidate).isNotBlank() && AiSettings.isConfigured(candidate)) {
                return getService(candidate)
            }
        }
        return firebase
    }
}
