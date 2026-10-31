package com.example.ai

/**
 * Factory to retrieve the active [AiService] provider based on selection or auto-detection.
 * Supports runtime API key configuration for user input.
 */
object AiServiceFactory {

    private val firebaseGemini = FirebaseGeminiProvider()

    private var _openAiKey: String = ""
    private var _geminiKey: String = ""
    private var _anthropicKey: String = ""
    private var _freeLlmApiKey: String = ""

    private val openAiProvider: RuntimeApiKeyProvider by lazy {
        RuntimeApiKeyProvider(
            "OpenAI",
            { _openAiKey.ifBlank { BuildConfig.OPENAI_API_KEY } },
            { apiKey, body ->
                com.squareup.okhttp3.Request.Builder()
                    .url("https://api.openai.com/v1/chat/completions")
                    .post(com.squareup.okhttp3.RequestBody.create("application/json", body.toString()))
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .build()
            }
        )
    }

    private val directGeminiProvider: RuntimeApiKeyProvider by lazy {
        RuntimeApiKeyProvider(
            "Gemini (Direct)",
            { _geminiKey.ifBlank { BuildConfig.GEMINI_API_KEY } },
            { apiKey, body ->
                val model = "gemini-2.5-flash"
                val requestUrl = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
                // For Gemini, we need different body structure
                val geminiBody = JSONObject().apply {
                    put("contents", org.json.JSONArray().apply {
                        put(org.json.JSONObject().apply {
                            put("parts", org.json.JSONArray().apply {
                                put(org.json.JSONObject().apply { put("text", body.toString()) })
                            })
                        })
                    })
                    put("generationConfig", org.json.JSONObject().apply {
                        put("temperature", 0.2)
                        put("maxOutputTokens", 8192)
                    })
                }
                com.squareup.okhttp3.Request.Builder()
                    .url(requestUrl)
                    .post(com.squareup.okhttp3.RequestBody.create("application/json", geminiBody.toString()))
                    .build()
            }
        )
    }

    private val anthropicProvider: RuntimeApiKeyProvider by lazy {
        RuntimeApiKeyProvider(
            "Anthropic",
            { _anthropicKey.ifBlank { BuildConfig.ANTHROPIC_API_KEY } },
            { apiKey, body ->
                val openAiBody = body // messages structure
                val anthropicBody = JSONObject().apply {
                    put("model", "claude-3-5-sonnet-20241022")
                    put("max_tokens", 8192)
                    put("system", BPY_SYSTEM_PROMPT)
                    put("messages", org.json.JSONArray().apply {
                        put(org.json.JSONObject().apply {
                            put("role", "user")
                            put("content", body.optJSONArray("messages")?.getJSONObject(0)?.getString("content") ?: "")
                        })
                    })
                }
                com.squareup.okhttp3.Request.Builder()
                    .url("https://api.anthropic.com/v1/messages")
                    .post(com.squareup.okhttp3.RequestBody.create("application/json", anthropicBody.toString()))
                    .addHeader("x-api-key", apiKey)
                    .addHeader("anthropic-version", "2023-06-01")
                    .addHeader("Content-Type", "application/json")
                    .build()
            }
        )
    }

    private val freeLlmApiProvider: RuntimeApiKeyProvider by lazy {
        RuntimeApiKeyProvider(
            "FreeLLMApi",
            { _freeLlmApiKey.ifBlank { BuildConfig.FREE_LMMAPI_KEY }.ifBlank { BuildConfig.OPENAI_API_KEY }.ifBlank { "sk-free" } },
            { apiKey, body ->
                com.squareup.okhttp3.Request.Builder()
                    .url("https://freellmapi.com/v1/chat/completions")
                    .post(com.squareup.okhttp3.RequestBody.create("application/json", body.toString()))
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .build()
            }
        )
    }

    fun configureApiKey(provider: AiProvider, key: String) {
        when (provider) {
            AiProvider.OPENAI -> _openAiKey = key
            AiProvider.GEMINI_DIRECT -> _geminiKey = key
            AiProvider.ANTHROPIC -> _anthropicKey = key
            AiProvider.FREE_LLM_API -> _freeLlmApiKey = key
            else -> {}
        }
    }

    fun getApiKey(provider: AiProvider): String = when (provider) {
        AiProvider.OPENAI -> _openAiKey.ifBlank { BuildConfig.OPENAI_API_KEY }
        AiProvider.GEMINI_DIRECT -> _geminiKey.ifBlank { BuildConfig.GEMINI_API_KEY }
        AiProvider.ANTHROPIC -> _anthropicKey.ifBlank { BuildConfig.ANTHROPIC_API_KEY }
        AiProvider.FREE_LLM_API -> _freeLlmApiKey.ifBlank { BuildConfig.FREE_LMMAPI_KEY }
        else -> ""
    }

    fun getService(provider: AiProvider): AiService {
        return when (provider) {
            AiProvider.GEMINI_FIREBASE -> firebaseGemini
            AiProvider.GEMINI_DIRECT -> directGeminiProvider
            AiProvider.OPENAI -> openAiProvider
            AiProvider.ANTHROPIC -> anthropicProvider
            AiProvider.FREE_LLM_API -> freeLlmApiProvider
            AiProvider.AUTO -> detectBestProvider()
        }
    }

    private fun detectBestProvider(): AiService {
        return when {
            openAiProvider.isAvailable -> openAiProvider
            directGeminiProvider.isAvailable -> directGeminiProvider
            anthropicProvider.isAvailable -> anthropicProvider
            firebaseGemini.isAvailable -> firebaseGemini
            else -> freeLlmApiProvider
        }
    }
}