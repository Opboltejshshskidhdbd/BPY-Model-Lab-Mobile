package com.example.ai

/**
 * Builds the USER messages. The system prompts live in BpySystemPrompt / BpyPlanSchema and are
 * sent as real system messages. Knowledge pages (BpyKnowledge) go into both the plan and the script prompt.
 * (The old box-heavy pattern examples are no longer included: they pushed the model toward cubes.)
 */
class BpyPromptBuilder {

    /** Pass 1 (user part). */
    fun buildPlanPrompt(userPrompt: String): String {
        // The planning pass is where a skill about form, proportion or style belongs: it is
        // the pass that decides what the model is before any geometry is written.
        val skillBlock = BpySkills.select(userPrompt, limit = 2)
            .joinToString("\n\n") { BpySkills.section(it.name).orEmpty() }
        val skillText = if (skillBlock.isBlank()) {
            ""
        } else {
            "\n\nSKILLS (read these before planning)\n$skillBlock"
        }
        return """
USER REQUEST
$userPrompt

REFERENCE KNOWLEDGE (use it to choose forms, proportions and techniques)
${BpyKnowledge.select(userPrompt)}$skillText

Plan this model as the JSON object described in the system message.
""".trimIndent()
    }

    /** Pass 2 (user part). planJson may be null when the plan pass failed. */
    fun buildScriptPrompt(userPrompt: String, planJson: String?): String {
        val planBlock = if (planJson.isNullOrBlank()) {
            "No plan was prepared. Design the model yourself first (silhouette, proportions, anchors, palette), then write the script."
        } else {
            "DESIGN PLAN (build every group; you may add detail but keep its anchors, palette and proportions)\n$planJson"
        }
        // The skills the request is actually about. The library is large and the model
        // does not need all of it; it needs the two or three that answer this question.
        val skillBlock = BpySkills.select(userPrompt, limit = 2)
            .joinToString("\n\n") { BpySkills.section(it.name).orEmpty() }
        val skillText = if (skillBlock.isBlank()) {
            ""
        } else {
            "\n\nSKILLS (read these before writing; they are the house way to do this kind of work)\n$skillBlock"
        }
        return """
USER REQUEST
$userPrompt

$planBlock

REFERENCE
${BpyEngineRef.CONTENT}

REFERENCE KNOWLEDGE (forms, proportions and techniques that apply to this request)
${BpyKnowledge.select(userPrompt)}$skillText

Now write the complete script. Real line breaks, 4-space indentation, one statement per line, sections with comment headers, and a print() summary as the last line. Output only the Python code.
""".trimIndent()
    }

    /** Single pass: request and reference in one go. */
    fun buildPrompt(userPrompt: String): String = buildScriptPrompt(userPrompt, null)
}
