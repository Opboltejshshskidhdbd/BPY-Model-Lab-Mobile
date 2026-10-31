package com.example.ai

/**
 * Available AI providers for BPY script generation.
 * AUTO lets the factory pick based on which API keys are configured.
 */
enum class AiProvider {
    GEMINI_FIREBASE,
    GEMINI_DIRECT,
    OPENAI,
    ANTHROPIC,
    FREE_LLM_API,
    AUTO
}