package com.example.ai

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

private const val AI_TAG = "AiClients"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
}

/** Models often wrap code in ```python fences; keep only the code. */
internal fun extractPythonCode(text: String): String {
    val match = Regex("```(?:python|py)?\\s*([\\s\\S]*?)```").find(text)
    val code = if (match != null) match.groupValues[1] else text
    return code.trim()
}

/** POSTs JSON and returns the parsed answer. Throws IllegalStateException with a readable message. */
private suspend fun postJson(url: String, body: JSONObject, headers: Map<String, String>): JSONObject {
    return withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
        for ((name, value) in headers) {
            builder.addHeader(name, value)
        }
        httpClient.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP " + response.code + ": " + text.take(300))
            }
            JSONObject(text)
        }
    }
}

private fun failure(provider: AiProvider, e: Exception): Result<String> {
    Log.e(AI_TAG, provider.displayName + " failed: " + e.message)
    return Result.failure<String>(IllegalStateException(provider.displayName + ": " + e.message))
}

/** OpenAI, FreeLLMAPI and any other server that speaks the OpenAI chat-completions format. */
class OpenAiCompatibleService(private val provider: AiProvider) : AiService {
    override val displayName: String = provider.displayName
    override val isAvailable: Boolean
        get() = AiSettings.isConfigured(provider)

    override suspend fun generateBpyScript(prompt: String, enableHighThinking: Boolean): Result<String> {
        return try {
            val baseUrl = AiSettings.baseUrl(provider)
            val model = AiSettings.model(provider)
            if (baseUrl.isBlank() || model.isBlank()) {
                return Result.failure<String>(IllegalStateException("Set the address and model for " + provider.displayName + " first."))
            }
            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", BPY_SYSTEM_PROMPT))
                .put(JSONObject().put("role", "user").put("content", prompt))
            val body = JSONObject()
                .put("model", model)
                .put("messages", messages)
            val headers = HashMap<String, String>()
            val key = AiSettings.apiKey(provider)
            if (key.isNotBlank()) {
                headers["Authorization"] = "Bearer " + key
            }
            val json = postJson(baseUrl + "/chat/completions", body, headers)
            val text = json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
            if (text.isBlank()) {
                Result.failure<String>(IllegalStateException(provider.displayName + " returned an empty answer."))
            } else {
                Result.success(extractPythonCode(text))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure(provider, e)
        }
    }
}

class AnthropicService : AiService {
    private val provider = AiProvider.ANTHROPIC
    override val displayName: String = provider.displayName
    override val isAvailable: Boolean
        get() = AiSettings.isConfigured(provider)

    override suspend fun generateBpyScript(prompt: String, enableHighThinking: Boolean): Result<String> {
        return try {
            val key = AiSettings.apiKey(provider)
            if (key.isBlank()) {
                return Result.failure<String>(IllegalStateException("Add your Anthropic API key first."))
            }
            val body = JSONObject()
                .put("model", AiSettings.model(provider))
                .put("max_tokens", 8192)
                .put("system", BPY_SYSTEM_PROMPT)
                .put(
                    "messages",
                    JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
                )
            val headers = HashMap<String, String>()
            headers["x-api-key"] = key
            headers["anthropic-version"] = "2023-06-01"
            val json = postJson("https://api.anthropic.com/v1/messages", body, headers)
            val blocks = json.optJSONArray("content")
            val text = StringBuilder()
            if (blocks != null) {
                for (i in 0 until blocks.length()) {
                    val block = blocks.optJSONObject(i)
                    if (block != null && block.optString("type") == "text") {
                        text.append(block.optString("text"))
                    }
                }
            }
            if (text.isBlank()) {
                Result.failure<String>(IllegalStateException("Anthropic returned an empty answer."))
            } else {
                Result.success(extractPythonCode(text.toString()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure(provider, e)
        }
    }
}

class GeminiDirectService : AiService {
    private val provider = AiProvider.GEMINI_DIRECT
    override val displayName: String = provider.displayName
    override val isAvailable: Boolean
        get() = AiSettings.isConfigured(provider)

    override suspend fun generateBpyScript(prompt: String, enableHighThinking: Boolean): Result<String> {
        return try {
            val key = AiSettings.apiKey(provider)
            if (key.isBlank()) {
                return Result.failure<String>(IllegalStateException("Add your Gemini API key first."))
            }
            val model = AiSettings.model(provider)
            val systemParts = JSONArray().put(JSONObject().put("text", BPY_SYSTEM_PROMPT))
            val userParts = JSONArray().put(JSONObject().put("text", prompt))
            val body = JSONObject()
                .put("system_instruction", JSONObject().put("parts", systemParts))
                .put(
                    "contents",
                    JSONArray().put(JSONObject().put("role", "user").put("parts", userParts))
                )
            val headers = HashMap<String, String>()
            headers["x-goog-api-key"] = key
            val url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent"
            val json = postJson(url, body, headers)
            val parts = json.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
            val text = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i)
                    if (part != null) {
                        text.append(part.optString("text"))
                    }
                }
            }
            if (text.isBlank()) {
                Result.failure<String>(IllegalStateException("Gemini returned an empty answer."))
            } else {
                Result.success(extractPythonCode(text.toString()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure(provider, e)
        }
    }
}

/** No AI: picks one of the built-in procedural scripts by keyword. Always available. */
class OfflineService : AiService {
    override val displayName: String = AiProvider.OFFLINE.displayName
    override val isAvailable: Boolean = true

    override suspend fun generateBpyScript(prompt: String, enableHighThinking: Boolean): Result<String> {
        return Result.success(OfflineBpyGenerator.generate(prompt))
    }
}
