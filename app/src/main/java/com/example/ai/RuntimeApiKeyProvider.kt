package com.example.ai

import android.util.Log
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException
import org.json.JSONObject

/**
 * OpenAI-compatible provider that uses a runtime API key.
 * Can be configured via RuntimeApiKeyProvider.setApiKey() for user input.
 * Supports FreeLLMApi endpoint when using "sk-free" or freellmapi.com keys.
 */
class RuntimeApiKeyProvider(
    private val providerName: String,
    private val apiKeyProvider: () -> String,
    private val requestBuilder: (String, JSONObject) -> com.squareup.okhttp3.Request
) : AiService {

    private val TAG = "RuntimeApiKeyProvider"

    private val client = com.squareup.okhttp3.OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    override val displayName: String = providerName
    override val isAvailable: Boolean
        get() = apiKeyProvider().isNotBlank()

    override suspend fun generateBpyScript(
        prompt: String,
        enableHighThinking: Boolean
    ): Result<String> = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val apiKey = apiKeyProvider()
        if (apiKey.isBlank()) {
            Log.w(TAG, "${providerName} key missing — using offline generator")
            return@withContext Result.success(OfflineBpyGenerator.generate(prompt))
        }

        val fullPrompt = "${BPY_SYSTEM_PROMPT}\n\nUser request: $prompt"
        val body = JSONObject().apply {
            put("model", if (enableHighThinking) "gpt-4o" else "gpt-4o-mini")
            put("messages", org.json.JSONArray().apply {
                put(org.json.JSONObject().apply {
                    put("role", "system")
                    put("content", BPY_SYSTEM_PROMPT)
                })
                put(org.json.JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                })
            })
            put("temperature", 0.2)
            put("max_tokens", 8192)
        }

        val request = requestBuilder(apiKey, body)

        try {
            val response = withTimeout(40_000L) { client.newCall(request).execute() }
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty().take(500)
                Log.e(TAG, "${providerName} HTTP ${response.code}: $errBody")
                return@withContext Result.success(OfflineBpyGenerator.generate(prompt))
            }

            val json = JSONObject(response.body!!.string())
            val text = json.optJSONArray("choices")
                ?.takeIf { it.length() > 0 }
                ?.getJSONObject(0)
                ?.getJSONObject("message")
                ?.getString("content")

            if (!text.isNullOrBlank()) {
                Result.success(extractPythonCode(text))
            } else {
                Result.success(OfflineBpyGenerator.generate(prompt))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "${providerName} call failed, using procedural generator: ${e.message}")
            Result.success(OfflineBpyGenerator.generate(prompt))
        }
    }

    private fun extractPythonCode(text: String): String {
        val codeFenceRegex = Regex("```(?:python|py)?\\s*([\\s\\S]*?)```")
        val match = codeFenceRegex.find(text)
        return if (match != null) match.groupValues[1].trim() else text.trim()
    }
}