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

    /**
     * Generate plain text (for prompt enhancement, etc).
     * @param prompt user request
     * @param enableHighThinking whether to use a high-reasoning model when supported
     */
    suspend fun generateText(prompt: String, enableHighThinking: Boolean = true): Result<String>

    /**
     * Generate with streaming logs for real-time thinking visualization.
     * @param prompt user request
     * @param enableHighThinking whether to use high-reasoning model
     * @param useTwoPass whether to use two-pass generation
     * @param onLog callback for streaming log chunks
     */
    suspend fun generateBpyScriptWithStreaming(
        prompt: String,
        enableHighThinking: Boolean = true,
        useTwoPass: Boolean = true,
        onLog: (String) -> Unit,
        /**
         * The script as the model writes it.
         *
         * The editor shows it while it arrives, so a slow model can be seen making
         * progress rather than leaving the person watching a spinner.
         */
        onScriptText: ((String) -> Unit)? = null
    ): Result<String>

    /**
     * Ask the model to fix a script that ran with errors.
     * @param request the user's original request
     * @param code the script that was run
     * @param problems one line per failed statement (or the fatal error)
     */
    suspend fun repairBpyScript(
        request: String,
        code: String,
        problems: List<String>,
        enableHighThinking: Boolean = true,
        onLog: (String) -> Unit
    ): Result<String> = Result.failure(UnsupportedOperationException("This provider cannot repair scripts"))
}
