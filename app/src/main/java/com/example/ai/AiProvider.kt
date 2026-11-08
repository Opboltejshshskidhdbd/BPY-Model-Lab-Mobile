package com.example.ai

/**
 * Providers the AI script generator can talk to.
 * AUTO picks the first provider that has an API key saved in the app, otherwise Gemini (Firebase).
 */
enum class AiProvider(val displayName: String) {
    AUTO("Auto-Detect"),
    GEMINI_FIREBASE("Gemini (Firebase)"),
    GEMINI_DIRECT("Gemini (Direct)"),
    OPENAI("OpenAI"),
    ANTHROPIC("Anthropic"),
    FREE_LLM_API("FreeLLMAPI (self-hosted)"),
    CUSTOM_OPENAI("Custom OpenAI-compatible"),
    OFFLINE("Offline templates")
}
