package com.example.ai

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Auto-expands short/vague user prompts into detailed design briefs
 * before feeding into two-pass generation.
 * Uses the currently selected provider's model.
 */
class BpyPromptEnhancer {
    private val TAG = "BpyPromptEnhancer"

    /**
     * Enhances prompt if it's short or vague.
     * Returns original prompt if already detailed enough.
     * @param userPrompt The user's original prompt
     * @param provider The currently selected AI provider (uses its model)
     */
    suspend fun enhanceIfNeeded(userPrompt: String, provider: AiProvider): String = withContext(Dispatchers.IO) {
        val trimmed = userPrompt.trim()
        val wordCount = trimmed.split("\\s+".toRegex()).size

        // Only short prompts are expanded. The old keyword check skipped almost everything
        // because words like "with", "model" and "design" matched.
        if (wordCount >= 14) {
            return@withContext trimmed
        }

        // Check if provider is configured
        if (!AiSettings.isConfigured(provider)) {
            Log.d(TAG, "Provider ${provider.displayName} not configured, skipping enhancement")
            return@withContext trimmed
        }

        Log.d(TAG, "Enhancing short prompt with ${provider.displayName}: '$trimmed' (${wordCount} words)")

        try {
            val service = AiServiceFactory.getService(provider)
            val enhanced = withTimeout(30_000L) {
                service.generateText(buildEnhancementPrompt(trimmed), false).getOrNull()
            }
            if (!enhanced.isNullOrBlank()) {
                Log.d(TAG, "Enhanced to: '$enhanced'")
                enhanced.trim()
            } else {
                trimmed
            }
        } catch (e: Exception) {
            Log.w(TAG, "Enhancement failed, using original: ${e.message}")
            trimmed
        }
    }

    private fun buildEnhancementPrompt(shortPrompt: String): String = """
        You are a 3D model design director. Expand this brief prompt into a RICH, DETAILED design specification.

        USER'S SHORT PROMPT: "$shortPrompt"

        OUTPUT: A design brief of 90-180 words, written in English, covering:
        1. SPECIFIC OBJECT TYPE & VARIANT (e.g., "1967 Ford Mustang fastback" not just "car")
        2. VISUAL STYLE & ERA (e.g., "vintage muscle car, aggressive stance, period-correct details")
        3. MATERIALS & COLORS (e.g., "candy apple red metallic paint, chrome bumpers, black vinyl interior")
        4. KEY FEATURES & DETAILS (e.g., "wire wheels, racing stripes, hood scoop revealing V8, side exhaust")
        5. PROPORTIONS & SCALE (e.g., "low wide stance, long hood short deck, realistic 4.7m length")
        6. STRUCTURAL BREAKDOWN (e.g., "chassis, body panels, engine, interior, suspension, wheels as separate groups")

        Write as if briefing a master 3D artist. Keep the user's own idea and every detail they asked for; add only what is missing. Describe a model that can be built from primitives, beams and tapered parts.
        NO markdown, NO commentary, ONLY the design brief.
    """.trimIndent()
}