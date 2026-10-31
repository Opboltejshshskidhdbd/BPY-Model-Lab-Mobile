package com.example.ai

import android.util.Log
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException
import org.json.JSONObject

/**
 * Anthropic Messages API provider via OkHttp.
 * Requires ANTHROPIC_API_KEY to be configured in .env.
 * Falls back to the offline generator when the key is missing or the call fails.
 */
class AnthropicProvider : AiService {

    private val TAG = "AnthropicProvider"

    override val displayName: String = "Anthropic"
    override val isAvailable: Boolean
        get() = BuildConfig.ANTHROPIC_API_KEY.isNotBlank()

    private val client = com.squareup.okhttp3.OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private val fastModel = "claude-3-5-sonnet-20241022"
    private val thinkingModel = "claude-3-5-sonnet-20241022"

    override suspend fun generateBpyScript(
        prompt: String,
        enableHighThinking: Boolean
    ): Result<String> = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val apiKey = BuildConfig.ANTHROPIC_API_KEY
        if (apiKey.isBlank()) {
            Log.w(TAG, "ANTHROPIC_API_KEY missing — using offline generator")
            return@withContext Result.success(OfflineBpyGenerator.generate(prompt))
        }

        val selectedModel = if (enableHighThinking) thinkingModel else fastModel

        val body = JSONObject().apply {
            put("model", selectedModel)
            put("max_tokens", 8192)
            put("system", BPY_SYSTEM_PROMPT)
            put("messages", org.json.JSONArray().apply {
                put(org.json.JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                })
            })
            if (enableHighThinking) {
                put("thinking", org.json.JSONObject().apply {
                    put("type", "enabled")
                    put("budget_tokens", 4096)
                })
            }
        }

        val request = com.squareup.okhttp3.Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .post(com.squareup.okhttp3.RequestBody.create("application/json", body.toString()))
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .build()

        try {
            val response = withTimeout(40_000L) { client.newCall(request).execute() }
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty().take(500)
                Log.e(TAG, "Anthropic HTTP ${response.code}: $errBody")
                return@withContext Result.success(OfflineBpyGenerator.generate(prompt))
            }

            val json = JSONObject(response.body!!.string())
            val text = json.optJSONArray("content")
                ?.takeIf { it.length() > 0 }
                ?.getJSONObject(0)
                ?.getString("text")

            if (!text.isNullOrBlank()) {
                Result.success(extractPythonCode(text))
            } else {
                Result.success(OfflineBpyGenerator.generate(prompt))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Anthropic call failed, using procedural generator: ${e.message}")
            Result.success(OfflineBpyGenerator.generate(prompt))
        }
    }

    private fun extractPythonCode(text: String): String {
        val codeFenceRegex = Regex("```(?:python|py)?\\s*([\\s\\S]*?)```")
        val match = codeFenceRegex.find(text)
        return if (match != null) match.groupValues[1].trim() else text.trim()
    }
}