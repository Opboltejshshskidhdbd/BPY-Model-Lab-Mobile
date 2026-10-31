package com.example.ai

/**
 * Common interface every AI provider implements.
 * All providers emit the same constrained BPY script format.
 */
interface AiService {
    /** Display name shown in UI. */
    val displayName: String

    /** True when this provider is actually usable (key present / SDK loaded). */
    val isAvailable: Boolean

    /**
     * Generate a Blender Python script from a natural-language prompt.
     * @param prompt user request
     * @param enableHighThinking whether to use a high-reasoning model when supported
     */
    suspend fun generateBpyScript(prompt: String, enableHighThinking: Boolean = true): Result<String>
}