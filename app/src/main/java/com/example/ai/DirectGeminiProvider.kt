package com.example.ai

import android.util.Log
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException
import org.json.JSONObject

/**
 * Gemini provider that calls the Gemini REST API directly via OkHttp.
 * Requires GEMINI_API_KEY to be configured in .env.
 * Falls back to the offline generator when the key is missing or the call fails.
 */
class DirectGeminiProvider : AiService {

    private val TAG = "DirectGeminiProvider"

    override val displayName: String = "Gemini (Direct)"
    override val isAvailable: Boolean
        get() = BuildConfig.GEMINI_API_KEY.isNotBlank()

    private val client = com.squareup.okhttp3.OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private val model = "gemini-2.5-flash"
    private val thinkingModel = "gemini-2.5-pro"

    override suspend fun generateBpyScript(
        prompt: String,
        enableHighThinking: Boolean
    ): Result<String> = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank()) {
            Log.w(TAG, "GEMINI_API_KEY missing — using offline generator")
            return@withContext Result.success(OfflineBpyGenerator.generate(prompt))
        }

        val fullPrompt = "${BPY_SYSTEM_PROMPT}\n\nUser request: $prompt"
        val selectedModel = if (enableHighThinking) thinkingModel else model

        val body = JSONObject().apply {
            put("contents", org.json.JSONArray().apply {
                put(org.json.JSONObject().apply {
                    put("parts", org.json.JSONArray().apply {
                        put(org.json.JSONObject().apply { put("text", fullPrompt) })
                    })
                })
            })
            put("generationConfig", org.json.JSONObject().apply {
                put("temperature", 0.2)
                put("topP", 0.8)
                put("maxOutputTokens", 8192)
            })
            if (enableHighThinking) {
                put("thinkingConfig", org.json.JSONObject().apply {
                    put("thinkingBudget", -1)
                })
            }
        }

        val requestUrl = "https://generativelanguage.googleapis.com/v1beta/models/$selectedModel:generateContent?key=$apiKey"
        val request = com.squareup.okhttp3.Request.Builder()
            .url(requestUrl)
            .post(com.squareup.okhttp3.RequestBody.create("application/json", body.toString()))
            .build()

        try {
            val response = withTimeout(40_000L) { client.newCall(request).execute() }
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty().take(500)
                Log.e(TAG, "Direct Gemini HTTP ${response.code}: $errBody")
                return@withContext Result.success(OfflineBpyGenerator.generate(prompt))
            }

            val json = JSONObject(response.body!!.string())
            val text = json.optJSONArray("candidates")
                ?.takeIf { it.length() > 0 }
                ?.getJSONObject(0)
                ?.getJSONObject("content")
                ?.getJSONArray("parts")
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
            Log.e(TAG, "Direct Gemini call failed, using procedural generator: ${e.message}")
            Result.success(OfflineBpyGenerator.generate(prompt))
        }
    }

    private fun extractPythonCode(text: String): String {
        val codeFenceRegex = Regex("```(?:python|py)?\\s*([\\s\\S]*?)```")
        val match = codeFenceRegex.find(text)
        return if (match != null) match.groupValues[1].trim() else text.trim()
    }
}