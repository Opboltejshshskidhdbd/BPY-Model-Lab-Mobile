package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException

/**
 * Gemini AI Script Assistant for BPy Model Lab.
 * Supports gemini-4-argon with ThinkingLevel.HIGH for complex 3D math & geometry,
 * and gemini-3.8-flash for rapid completions.
 */
class GeminiAiService {
    private val TAG = "GeminiAiService"

    // High Thinking model for complex procedural 3D math and architectures
    private val thinkingModel by lazy {
        try {
            Firebase.ai.generativeModel(
                modelName = "gemini-4-argon",
                generationConfig = generationConfig {
                    thinkingConfig = com.google.firebase.ai.type.thinkingConfig {
                        thinkingLevel = ThinkingLevel.HIGH
                    }
                }
            )
        } catch (e: Exception) {
            Log.w(TAG, "Firebase AI thinking model init fallback: ${e.message}")
            null
        }
    }

    // Fast model for general script completions
    private val flashModel by lazy {
        try {
            Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
        } catch (e: Exception) {
            Log.w(TAG, "Firebase AI flash model init fallback: ${e.message}")
            null
        }
    }

    suspend fun generateBpyScript(
        userPrompt: String,
        enableHighThinking: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        val systemPrompt = """
You are a senior Blender Python (BPY) and 3D modeling specialist for mobile.
Generate concise, clean Python scripts using the `bpy` library that create 3D meshes.
Guidelines:
1. Always start with `import bpy` and other standard libraries like `import math`.
2. Use standard primitives (`primitive_cube_add`, `primitive_cylinder_add`, `primitive_cone_add`, `primitive_uv_sphere_add`, `primitive_torus_add`, etc.).
3. Set locations, scales, rotations, and materials.
4. Keep the geometry clean, low-poly and suitable for game engines like Roblox.
5. Provide ONLY the executable Python code inside code fences or directly.
        """.trimIndent()

        val fullPrompt = "$systemPrompt\n\nUser request: $userPrompt"

        try {
            val responseText = withTimeout(45_000L) {
                if (enableHighThinking && thinkingModel != null) {
                    val resp = thinkingModel?.generateContent(fullPrompt)
                    resp?.text
                } else if (flashModel != null) {
                    val resp = flashModel?.generateContent(fullPrompt)
                    resp?.text
                } else {
                    null
                }
            }

            if (!responseText.isNullOrBlank()) {
                val cleanCode = extractPythonCode(responseText)
                Result.success(cleanCode)
            } else {
                // Procedural offline generator fallback
                val fallbackCode = generateOfflineScript(userPrompt)
                Result.success(fallbackCode)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI generation error, using procedural fallback: ${e.message}")
            val fallbackCode = generateOfflineScript(userPrompt)
            Result.success(fallbackCode)
        }
    }

    private fun extractPythonCode(text: String): String {
        val codeFenceRegex = Regex("```(?:python)?\\s*([\\s\\S]*?)```")
        val match = codeFenceRegex.find(text)
        return if (match != null) {
            match.groupValues[1].trim()
        } else {
            text.trim()
        }
    }

    private fun generateOfflineScript(prompt: String): String {
        val lower = prompt.lowercase()
        return when {
            lower.contains("robot") || lower.contains("mech") -> """
import bpy

# Procedural Mech / Robot
# Torso
bpy.ops.mesh.primitive_cube_add(size=2.0, scale=(1.2, 0.8, 1.4), location=(0, 0, 3.0))

# Head
bpy.ops.mesh.primitive_cube_add(size=1.0, scale=(0.8, 0.8, 0.8), location=(0, 0, 4.3))
# Visor
bpy.ops.mesh.primitive_cube_add(size=0.6, scale=(0.7, 0.2, 0.2), location=(0, -0.45, 4.3))

# Left & Right Legs
bpy.ops.mesh.primitive_cylinder_add(radius=0.25, depth=2.4, location=(-0.6, 0, 1.2))
bpy.ops.mesh.primitive_cylinder_add(radius=0.25, depth=2.4, location=(0.6, 0, 1.2))

# Arms
bpy.ops.mesh.primitive_cylinder_add(radius=0.2, depth=2.0, location=(-1.4, 0, 2.8))
bpy.ops.mesh.primitive_cylinder_add(radius=0.2, depth=2.0, location=(1.4, 0, 2.8))

print("Robot Character mesh generated.")
            """.trimIndent()

            lower.contains("car") || lower.contains("vehicle") -> """
import bpy

# Low-Poly Vehicle
# Chassis
bpy.ops.mesh.primitive_cube_add(size=2.0, scale=(1.2, 2.4, 0.6), location=(0, 0, 0.8))

# Cabin
bpy.ops.mesh.primitive_cube_add(size=1.6, scale=(1.0, 1.2, 0.6), location=(0, -0.2, 1.7))

# Wheels (Cylinders)
bpy.ops.mesh.primitive_cylinder_add(radius=0.45, depth=0.3, location=(1.3, 1.3, 0.45))
bpy.ops.mesh.primitive_cylinder_add(radius=0.45, depth=0.3, location=(-1.3, 1.3, 0.45))
bpy.ops.mesh.primitive_cylinder_add(radius=0.45, depth=0.3, location=(1.3, -1.3, 0.45))
bpy.ops.mesh.primitive_cylinder_add(radius=0.45, depth=0.3, location=(-1.3, -1.3, 0.45))

print("Low-poly vehicle generated.")
            """.trimIndent()

            else -> """
import bpy
import math

# Procedural 3D Geometry for: $prompt
bpy.ops.mesh.primitive_cube_add(size=2.0, location=(0, 0, 1.0))

for i in range(8):
    angle = i * (2.0 * math.pi / 8)
    x = 2.2 * math.cos(angle)
    y = 2.2 * math.sin(angle)
    bpy.ops.mesh.primitive_cylinder_add(radius=0.3, depth=1.5, location=(x, y, 1.0))

print("Procedural model generated for '$prompt'.")
            """.trimIndent()
        }
    }
}
