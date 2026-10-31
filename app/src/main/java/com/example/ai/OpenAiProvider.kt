package com.example.ai

import android.util.Log
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException
import org.json.JSONObject

/**
 * OpenAI Chat Completions provider via OkHttp.
 * Requires OPENAI_API_KEY to be configured in .env.
 * Falls back to the offline generator when the key is missing or the call fails.
 */
class OpenAiProvider : AiService {

    private val TAG = "OpenAiProvider"

    override val displayName: String = "OpenAI"
    override val isAvailable: Boolean
        get() = BuildConfig.OPENAI_API_KEY.isNotBlank()

    private val client = com.squareup.okhttp3.OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private val fastModel = "gpt-4o-mini"
    private val thinkingModel = "gpt-4o"

    override suspend fun generateBpyScript(
        prompt: String,
        enableHighThinking: Boolean
    ): Result<String> = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val apiKey = BuildConfig.OPENAI_API_KEY
        if (apiKey.isBlank()) {
            Log.w(TAG, "OPENAI_API_KEY missing — using offline generator")
            return@withContext Result.success(OfflineBpyGenerator.generate(prompt))
        }

        val fullPrompt = "${BPY_SYSTEM_PROMPT}\n\nUser request: $prompt"
        val selectedModel = if (enableHighThinking) thinkingModel else fastModel

        val body = JSONObject().apply {
            put("model", selectedModel)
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

        val request = com.squareup.okhttp3.Request.Builder()
            .url("https://api.openai.com/v1/chat/completions")
            .post(com.squareup.okhttp3.RequestBody.create("application/json", body.toString()))
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .build()

        try {
            val response = withTimeout(40_000L) { client.newCall(request).execute() }
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty().take(500)
                Log.e(TAG, "OpenAI HTTP ${response.code}: $errBody")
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
            Log.e(TAG, "OpenAI call failed, using procedural generator: ${e.message}")
            Result.success(OfflineBpyGenerator.generate(prompt))
        }
    }

    private fun extractPythonCode(text: String): String {
        val codeFenceRegex = Regex("```(?:python|py)?\\s*([\\s\\S]*?)```")
        val match = codeFenceRegex.find(text)
        return if (match != null) match.groupValues[1].trim() else text.trim()
    }
}