package com.example.ai

/**
 * Builds optimized prompts for BPy model generation.
 * Assembles the system prompt, engine reference, and pattern examples.
 */
class BpyPromptBuilder {

    /**
     * Builds a prompt tailored to the user request.
     * @param userPrompt The user's natural language request.
     * @return Full system prompt + engine reference + relevant pattern examples + user request.
     */
    fun buildPrompt(userPrompt: String): String {
        val relevantExamples = BpyPatternExamples.selectExamples(userPrompt)

        return """
            $BPY_SYSTEM_PROMPT

            --- ENGINE REFERENCE ---
            ${BpyEngineRef.CONTENT}

            --- PATTERN EXAMPLES (Re-use these logic patterns for your model) ---
            ${relevantExamples.joinToString("\n---\n")}

            --- USER REQUEST ---
            $userPrompt

            --- INSTRUCTIONS ---
            1. Write a complete Blender Python script.
            2. Follow the Z-UP rule and engine reference exactly.
            3. Use the pattern examples provided above for complex assemblies.
            4. If the model has multiple parts, layer them along the Z-axis.
            5. Output ONLY the Python code, no markdown, no explanation.
            6. End with one short print() summary.
        """.trimIndent()
    }
}