package com.example.ai

/**
 * Builds the USER messages. The system prompts live in BpySystemPrompt / BpyPlanSchema and are
 * sent as real system messages. Knowledge pages (BpyKnowledge) go into both the plan and the script prompt.
 * (The old box-heavy pattern examples are no longer included: they pushed the model toward cubes.)
 */
class BpyPromptBuilder {

    /** Pass 1 (user part). */
    fun buildPlanPrompt(userPrompt: String): String = """
USER REQUEST
$userPrompt

REFERENCE KNOWLEDGE (use it to choose forms, proportions and techniques)
${BpyKnowledge.select(userPrompt)}

Plan this model as the JSON object described in the system message.
""".trimIndent()

    /** Pass 2 (user part). planJson may be null when the plan pass failed. */
    fun buildScriptPrompt(userPrompt: String, planJson: String?): String {
        val planBlock = if (planJson.isNullOrBlank()) {
            "No plan was prepared. Design the model yourself first (silhouette, proportions, anchors, palette), then write the script."
        } else {
            "DESIGN PLAN (build every group; you may add detail but keep its anchors, palette and proportions)\n$planJson"
        }
        return """
USER REQUEST
$userPrompt

$planBlock

REFERENCE
${BpyEngineRef.CONTENT}

REFERENCE KNOWLEDGE (forms, proportions and techniques that apply to this request)
${BpyKnowledge.select(userPrompt)}

Now write the complete script. Real line breaks, 4-space indentation, one statement per line, sections with comment headers, and a print() summary as the last line. Output only the Python code.
""".trimIndent()
    }

    /** Single pass: request and reference in one go. */
    fun buildPrompt(userPrompt: String): String = buildScriptPrompt(userPrompt, null)
}
