package com.example.ai

import android.content.Context
import android.content.SharedPreferences

/**
 * API keys, models and endpoints typed by the user inside the app.
 * Everything stays on this phone (private SharedPreferences, excluded from cloud backup).
 * Nothing is compiled into the APK.
 */
object AiSettings {
    private const val PREFS_NAME = "bpy_ai_settings"
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun read(name: String, fallback: String): String {
        return prefs?.getString(name, null) ?: fallback
    }

    private fun write(name: String, value: String) {
        prefs?.edit()?.putString(name, value)?.apply()
    }

    fun selectedProvider(): AiProvider {
        val saved = read("selected_provider", AiProvider.AUTO.name)
        return try {
            AiProvider.valueOf(saved)
        } catch (e: IllegalArgumentException) {
            AiProvider.AUTO
        }
    }

    fun setSelectedProvider(provider: AiProvider) {
        write("selected_provider", provider.name)
    }

    fun apiKey(provider: AiProvider): String {
        return read("key_" + provider.name, "")
    }

    fun setApiKey(provider: AiProvider, value: String) {
        write("key_" + provider.name, value.trim())
    }

    fun defaultModel(provider: AiProvider): String {
        return when (provider) {
            AiProvider.OPENAI -> "gpt-4o"
            AiProvider.ANTHROPIC -> "claude-sonnet-5-5"
            AiProvider.GEMINI_DIRECT -> "gemini-2.5-flash"
            AiProvider.FREE_LLM_API -> "freellmapi/auto"
            else -> ""
        }
    }

    fun model(provider: AiProvider): String {
        val saved = read("model_" + provider.name, "")
        return if (saved.isBlank()) defaultModel(provider) else saved
    }

    fun setModel(provider: AiProvider, value: String) {
        write("model_" + provider.name, value.trim())
    }

    fun defaultBaseUrl(provider: AiProvider): String {
        return when (provider) {
            AiProvider.OPENAI -> "https://api.openai.com/v1"
            AiProvider.FREE_LLM_API -> "http://127.0.0.1:3001/v1"
            else -> ""
        }
    }

    fun baseUrl(provider: AiProvider): String {
        val saved = read("url_" + provider.name, "")
        return if (saved.isBlank()) defaultBaseUrl(provider) else saved
    }

    fun setBaseUrl(provider: AiProvider, value: String) {
        write("url_" + provider.name, value.trim().trimEnd('/'))
    }

    /** Providers that need a key, model or address typed by the user. */
    fun isConfigurable(provider: AiProvider): Boolean {
        return when (provider) {
            AiProvider.OPENAI,
            AiProvider.ANTHROPIC,
            AiProvider.GEMINI_DIRECT,
            AiProvider.FREE_LLM_API,
            AiProvider.CUSTOM_OPENAI -> true
            else -> false
        }
    }

    /** Only the OpenAI-style providers have an editable address. */
    fun hasBaseUrl(provider: AiProvider): Boolean {
        return provider == AiProvider.OPENAI ||
            provider == AiProvider.FREE_LLM_API ||
            provider == AiProvider.CUSTOM_OPENAI
    }

    /** True when the provider has everything it needs to be called. */
    fun isConfigured(provider: AiProvider): Boolean {
        return when (provider) {
            AiProvider.OPENAI,
            AiProvider.ANTHROPIC,
            AiProvider.GEMINI_DIRECT -> apiKey(provider).isNotBlank()
            AiProvider.FREE_LLM_API -> baseUrl(provider).isNotBlank()
            AiProvider.CUSTOM_OPENAI -> baseUrl(provider).isNotBlank() && model(provider).isNotBlank()
            AiProvider.GEMINI_FIREBASE -> true
            AiProvider.OFFLINE -> true
            AiProvider.AUTO -> true
        }
    }
}
