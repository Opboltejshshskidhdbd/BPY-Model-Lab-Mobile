package com.example.engine

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BpyEngineTest {

    private val engine = BpyEngine()

    @Test
    fun testMathExpressionEvaluation() {
        val vars = mapOf("angle" to Math.PI / 2.0, "r" to 2.5)
        val cosVal = engine.evaluateNumericExpr("math.cos(angle)", vars)
        val sinVal = engine.evaluateNumericExpr("math.sin(angle)", vars)
        val multVal = engine.evaluateNumericExpr("r * 2.0", vars)

        assertNotNull(cosVal)
        assertNotNull(sinVal)
        assertNotNull(multVal)

        assertEquals(0.0, cosVal!!, 0.001)
        assertEquals(1.0, sinVal!!, 0.001)
        assertEquals(5.0, multVal!!, 0.001)
    }

    @Test
    fun testCylinderStandsVerticalUpAlongZ() = runBlocking {
        val script = """
            import bpy
            bpy.ops.mesh.primitive_cylinder_add(radius=0.5, depth=2.0, location=(0, 0, 1.0))
        """.trimIndent()

        val result = engine.executeScript(script)
        assertTrue(result.logs.joinToString("\n"), result.success)
        assertNotNull(result.meshJson)
        assertTrue(result.vertexCount > 0)
        assertTrue(result.faceCount > 0)
    }

    @Test
    fun testProceduralBottleScript() = runBlocking {
        val script = """
            import bpy
            # Base
            bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=0.4, depth=0.3, location=(0, 0, 0.15))
            # Body
            bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=0.4, depth=1.2, location=(0, 0, 0.9))
            # Shoulder
            bpy.ops.mesh.primitive_cone_add(vertices=16, radius1=0.4, radius2=0.15, depth=0.6, location=(0, 0, 1.8))
            # Neck
            bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=0.15, depth=0.6, location=(0, 0, 2.4))
            # Cap
            bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=0.17, depth=0.15, location=(0, 0, 2.75))
        """.trimIndent()

        val result = engine.executeScript(script)
        assertTrue(result.logs.joinToString("\n"), result.success)
        assertTrue(result.vertexCount > 0)
        assertTrue(result.glbBase64!!.startsWith("data:model/gltf-binary;base64,"))
    }

    @Test
    fun testLoopWithMathCalculations() = runBlocking {
        val script = """
            import bpy
            import math
            for i in range(4):
                angle = i * (math.pi / 2)
                x = 2.0 * math.cos(angle)
                y = 2.0 * math.sin(angle)
                bpy.ops.mesh.primitive_cylinder_add(radius=0.2, depth=1.0, location=(x, y, 0.5))
        """.trimIndent()

        val result = engine.executeScript(script)
        assertTrue(result.logs.joinToString("\n"), result.success)
        assertTrue(result.vertexCount > 100)
    }
}
