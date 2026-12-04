package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/** Long scripts need room: the old clients sent no limit (OpenAI/Gemini) or 8192 (Anthropic) and got cut off. */
internal const val MAX_OUTPUT_TOKENS = 32000
private const val THINKING_BUDGET = 8000

private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(240, TimeUnit.SECONDS)
        .build()
}

/** Kept for any caller outside this package of files; delegates to the shared sanitizer. */
internal fun extractPythonCode(text: String): String = ScriptSanitizer.clean(text)

internal class HttpFailure(val code: Int, val body: String) :
    IllegalStateException("HTTP $code: ${body.take(300)}")

/** POSTs JSON and feeds every SSE "data:" line to onData. Cancels the network call when the coroutine is cancelled. */
private suspend fun postSse(
    url: String,
    body: JSONObject,
    headers: Map<String, String>,
    onData: (String) -> Unit
) = withContext(Dispatchers.IO) {
    val builder = Request.Builder().url(url).post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
    for ((name, value) in headers) builder.addHeader(name, value)
    builder.addHeader("Accept", "text/event-stream")
    val call = httpClient.newCall(builder.build())
    val handle = coroutineContext[Job]?.invokeOnCompletion { cause -> if (cause != null) call.cancel() }
    try {
        call.execute().use { response ->
            if (!response.isSuccessful) {
                throw HttpFailure(response.code, response.body?.string().orEmpty())
            }
            val source = response.body?.source() ?: return@use
            while (true) {
                coroutineContext.ensureActive()
                val line = source.readUtf8Line() ?: break
                if (line.startsWith("data:")) {
                    val data = line.removePrefix("data:").trim()
                    if (data.isNotEmpty()) onData(data)
                }
            }
        }
    } finally {
        handle?.dispose()
    }
}

// --------------------------------------------------------------------------------------
// OpenAI and every server that speaks /chat/completions
// --------------------------------------------------------------------------------------

private class OpenAiCompleter(private val provider: AiProvider) : Completer {
    override suspend fun complete(
        system: String,
        turns: List<ChatTurn>,
        thinking: Boolean,
        onText: (Int, String) -> Unit,
        onThought: (String) -> Unit
    ): Completion {
        val baseUrl = AiSettings.baseUrl(provider)
        val model = AiSettings.model(provider)
        if (baseUrl.isBlank() || model.isBlank()) {
            throw IllegalStateException("Set the address and model for ${provider.displayName} first.")
        }
        val official = baseUrl.contains("api.openai.com")
        var tokenField = if (official) "max_completion_tokens" else "max_tokens"
        var swapped = false
        while (true) {
            try {
                return attempt(baseUrl, model, tokenField, system, turns, onText, onThought)
            } catch (e: HttpFailure) {
                val mentionsTokens = e.body.contains("max_tokens") || e.body.contains("max_completion_tokens")
                if (e.code == 400 && mentionsTokens && !swapped) {
                    swapped = true
                    tokenField = if (tokenField == "max_tokens") "max_completion_tokens" else "max_tokens"
                } else {
                    throw e
                }
            }
        }
    }

    private suspend fun attempt(
        baseUrl: String,
        model: String,
        tokenField: String,
        system: String,
        turns: List<ChatTurn>,
        onText: (Int, String) -> Unit,
        onThought: (String) -> Unit
    ): Completion {
        val messages = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        for (t in turns) messages.put(JSONObject().put("role", t.role).put("content", t.content))
        val body = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("stream", true)
            .put(tokenField, MAX_OUTPUT_TOKENS)
        val headers = HashMap<String, String>()
        val key = AiSettings.apiKey(provider)
        if (key.isNotBlank()) headers["Authorization"] = "Bearer $key"

        val text = StringBuilder()
        var truncated = false
        postSse("$baseUrl/chat/completions", body, headers) { data ->
            if (data == "[DONE]") return@postSse
            try {
                val choice = JSONObject(data).optJSONArray("choices")?.optJSONObject(0) ?: return@postSse
                val delta = choice.optJSONObject("delta")
                if (delta != null) {
                    // Some servers (DeepSeek-style) return real reasoning in these fields.
                    val reasoning = delta.optString("reasoning_content", "").ifEmpty { delta.optString("reasoning", "") }
                    if (reasoning.isNotEmpty()) onThought(reasoning)
                    val piece = delta.optString("content", "")
                    if (piece.isNotEmpty()) {
                        text.append(piece)
                        onText(text.length, text.toString())
                    }
                }
                if (choice.optString("finish_reason") == "length") truncated = true
            } catch (_: Exception) {
                // malformed keep-alive chunk
            }
        }
        return Completion(text.toString(), truncated)
    }
}

internal class OpenAiCompatibleService(provider: AiProvider) : PipelineAiService(
    provider.displayName,
    OpenAiCompleter(provider),
    { AiSettings.isConfigured(provider) }
)

// --------------------------------------------------------------------------------------
// Anthropic
// --------------------------------------------------------------------------------------

private class AnthropicCompleter : Completer {
    private val provider = AiProvider.ANTHROPIC

    override suspend fun complete(
        system: String,
        turns: List<ChatTurn>,
        thinking: Boolean,
        onText: (Int, String) -> Unit,
        onThought: (String) -> Unit
    ): Completion {
        val key = AiSettings.apiKey(provider)
        if (key.isBlank()) throw IllegalStateException("Add your Anthropic API key first.")
        return try {
            attempt(key, system, turns, thinking, onText, onThought)
        } catch (e: HttpFailure) {
            // A model that rejects the thinking parameter still has to work.
            if (thinking && e.code == 400 && e.body.contains("thinking", ignoreCase = true)) {
                attempt(key, system, turns, false, onText, onThought)
            } else {
                throw e
            }
        }
    }

    private suspend fun attempt(
        key: String,
        system: String,
        turns: List<ChatTurn>,
        thinking: Boolean,
        onText: (Int, String) -> Unit,
        onThought: (String) -> Unit
    ): Completion {
        val messages = JSONArray()
        for (t in turns) messages.put(JSONObject().put("role", t.role).put("content", t.content))
        val body = JSONObject()
            .put("model", AiSettings.model(provider))
            .put("max_tokens", MAX_OUTPUT_TOKENS)
            .put("system", system)
            .put("messages", messages)
            .put("stream", true)
        if (thinking) {
            body.put("thinking", JSONObject().put("type", "enabled").put("budget_tokens", THINKING_BUDGET))
        }
        val headers = HashMap<String, String>()
        headers["x-api-key"] = key
        headers["anthropic-version"] = "2023-06-01"

        val text = StringBuilder()
        var truncated = false
        postSse("https://api.anthropic.com/v1/messages", body, headers) { data ->
            try {
                val event = JSONObject(data)
                when (event.optString("type")) {
                    "content_block_delta" -> {
                        val delta = event.optJSONObject("delta") ?: return@postSse
                        when (delta.optString("type")) {
                            "text_delta" -> {
                                text.append(delta.optString("text"))
                                onText(text.length, text.toString())
                            }
                            "thinking_delta" -> onThought(delta.optString("thinking"))
                        }
                    }
                    "message_delta" -> {
                        if (event.optJSONObject("delta")?.optString("stop_reason") == "max_tokens") truncated = true
                    }
                    "error" -> throw IllegalStateException(
                        event.optJSONObject("error")?.optString("message") ?: "Anthropic stream error"
                    )
                }
            } catch (e: IllegalStateException) {
                throw e
            } catch (_: Exception) {
                // malformed chunk
            }
        }
        return Completion(text.toString(), truncated)
    }
}

internal class AnthropicService : PipelineAiService(
    AiProvider.ANTHROPIC.displayName,
    AnthropicCompleter(),
    { AiSettings.isConfigured(AiProvider.ANTHROPIC) }
)

// --------------------------------------------------------------------------------------
// Gemini through an API key typed in the app
// --------------------------------------------------------------------------------------

private class GeminiDirectCompleter : Completer {
    private val provider = AiProvider.GEMINI_DIRECT

    override suspend fun complete(
        system: String,
        turns: List<ChatTurn>,
        thinking: Boolean,
        onText: (Int, String) -> Unit,
        onThought: (String) -> Unit
    ): Completion {
        val key = AiSettings.apiKey(provider)
        if (key.isBlank()) throw IllegalStateException("Add your Gemini API key first.")
        return try {
            attempt(key, system, turns, thinking, onText, onThought)
        } catch (e: HttpFailure) {
            if (thinking && e.code == 400) {
                attempt(key, system, turns, false, onText, onThought)
            } else {
                throw e
            }
        }
    }

    private suspend fun attempt(
        key: String,
        system: String,
        turns: List<ChatTurn>,
        thinking: Boolean,
        onText: (Int, String) -> Unit,
        onThought: (String) -> Unit
    ): Completion {
        val contents = JSONArray()
        for (t in turns) {
            contents.put(
                JSONObject()
                    .put("role", if (t.role == "assistant") "model" else "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", t.content)))
            )
        }
        val generationConfig = JSONObject().put("maxOutputTokens", MAX_OUTPUT_TOKENS)
        if (thinking) {
            generationConfig.put("thinkingConfig", JSONObject().put("includeThoughts", true))
        }
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
            .put("generationConfig", generationConfig)
        val headers = HashMap<String, String>()
        headers["x-goog-api-key"] = key
        val url = "https://generativelanguage.googleapis.com/v1beta/models/" +
            AiSettings.model(provider) + ":streamGenerateContent?alt=sse"

        val text = StringBuilder()
        var truncated = false
        postSse(url, body, headers) { data ->
            try {
                val candidate = JSONObject(data).optJSONArray("candidates")?.optJSONObject(0) ?: return@postSse
                val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        val piece = part.optString("text", "")
                        if (piece.isEmpty()) continue
                        if (part.optBoolean("thought", false)) {
                            onThought(piece)
                        } else {
                            text.append(piece)
                            onText(text.length, text.toString())
                        }
                    }
                }
                if (candidate.optString("finishReason") == "MAX_TOKENS") truncated = true
            } catch (_: Exception) {
                // malformed chunk
            }
        }
        return Completion(text.toString(), truncated)
    }
}

internal class GeminiDirectService : PipelineAiService(
    AiProvider.GEMINI_DIRECT.displayName,
    GeminiDirectCompleter(),
    { AiSettings.isConfigured(AiProvider.GEMINI_DIRECT) }
)

// --------------------------------------------------------------------------------------
// No AI: keyword templates. Only used when the user picks "Offline templates".
// --------------------------------------------------------------------------------------

class OfflineService : AiService {
    override val displayName: String = AiProvider.OFFLINE.displayName
    override val isAvailable: Boolean = true

    override suspend fun generateBpyScript(prompt: String, enableHighThinking: Boolean): Result<String> {
        return Result.success(OfflineBpyGenerator.generate(prompt))
    }

    override suspend fun generateText(prompt: String, enableHighThinking: Boolean): Result<String> {
        return Result.success("Offline mode: $prompt")
    }

    override suspend fun generateBpyScriptWithStreaming(
        prompt: String,
        enableHighThinking: Boolean,
        useTwoPass: Boolean,
        onLog: (String) -> Unit,
        onScriptText: ((String) -> Unit)? = null
    ): Result<String> {
        onLog("⚡ Offline template generator (no AI is used)")
        return generateBpyScript(prompt, enableHighThinking)
    }
}
