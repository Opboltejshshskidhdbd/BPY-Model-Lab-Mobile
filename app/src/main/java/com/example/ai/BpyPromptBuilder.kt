package com.example.ai

/**
 * Builds the USER messages. The system prompts live in BpySystemPrompt / BpyPlanSchema and are
 * sent as real system messages (the old version pasted the system prompt into the user message).
 */
class BpyPromptBuilder {

    private fun examples(userPrompt: String): String {
        val picked = BpyPatternExamples.selectExamples(userPrompt).take(2)
        return picked.joinToString("\n\n# ----- next example -----\n\n")
    }

    private val carWords = Regex(
        "\\b(car|cars|camaro|mustang|corvette|ferrari|lamborghini|porsche|sedan|suv|coupe|hatchback|supercar|racer|muscle car|sports car)\\b"
    )
    private val swordWords = Regex(
        "\\b(sword|swords|katana|saber|sabre|scimitar|longsword|claymore|broadsword|greatsword)\\b"
    )

    /** A hard instruction when the ORIGINAL request clearly names a subject that has a tested generator. */
    private fun generatorDirective(request: String): String {
        val t = request.lowercase()
        return when {
            carWords.containsMatchIn(t) ->
                "REQUIRED: this request is a car. After creating your materials, call car(...) exactly once with " +
                    "parameters that match the request (style, length, width, height, body colour from make_mat, and the " +
                    "options stripes, spoiler, hood_scoop, flares, spokes that the request implies). Do NOT build the body, " +
                    "wheels, cabin, lights, bumpers, mirrors, seats or steering wheel yourself. Only add extra parts the " +
                    "request names that car() cannot do, placed with the returned anchors."
            swordWords.containsMatchIn(t) ->
                "REQUIRED: this request is a sword. After creating your materials, call sword(...) exactly once with " +
                    "parameters that match the request (style, blade_length, blade_width, guard_width, grip_length, curve, " +
                    "materials from make_mat, glow for a glowing fuller, gem for glowing gems). Do NOT build the blade, " +
                    "guard, grip or pommel yourself. Only add extra parts the request names that sword() cannot do " +
                    "(scabbard, runes, chains), placed with the returned anchors."
            else -> ""
        }
    }

    /** Pass 1 (user part). */
    fun buildPlanPrompt(userPrompt: String): String = """
USER REQUEST
$userPrompt

Plan this model as the JSON object described in the system message.
${generatorDirective(userPrompt)}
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

${generatorDirective(userPrompt)}

$BPY_REFERENCE_TITLE
${BpyEngineRef.CONTENT}

STYLE AND STRUCTURE EXAMPLES (study how they are organised and how parts connect; the helper names are the pre-loaded library, do not copy their content)
${examples(userPrompt)}

Now write the complete script. Real line breaks, 4-space indentation, one statement per line, sections with comment headers, and a print() summary as the last line. Output only the Python code.
""".trimIndent()
    }

    /** Single pass: request, reference and examples in one go. */
    fun buildPrompt(userPrompt: String): String = buildScriptPrompt(userPrompt, null)

    companion object {
        private const val BPY_REFERENCE_TITLE = "REFERENCE"
    }
}
