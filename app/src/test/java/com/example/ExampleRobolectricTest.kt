package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BpyEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("BPy Model Lab", appName)
  }

  @Test
  fun `bpy engine executes primitive script and generates glb`() = runBlocking {
    val engine = BpyEngine()
    val script = """
      import bpy
      bpy.ops.mesh.primitive_cube_add(size=2.0, location=(0, 0, 0))
      bpy.ops.mesh.primitive_cylinder_add(radius=1.0, depth=2.0, location=(3, 0, 0))
    """.trimIndent()

    val result = engine.executeScript(script)
    assertTrue("Execution should succeed", result.success)
    assertNotNull("GLB Base64 should not be null", result.glbBase64)
    assertTrue("Vertices should be generated", result.vertexCount > 0)
    assertTrue("Faces should be generated", result.faceCount > 0)
    assertNotNull("Mesh JSON should not be null", result.meshJson)
    assertTrue("Mesh JSON should contain vertices", result.meshJson!!.contains("vertices"))
  }
}
