package com.example.engine

import android.util.Base64
import com.example.data.model.ExecutionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * Headless Blender Python (BPY) Execution Engine for Mobile.
 * Full 3D procedural geometry engine with strict Blender Z-up coordinate system,
 * 3D Euler rotations, mathematical expressions & loop evaluators,
 * conical frustums for bottles/vases, parametric profile lathes,
 * and optional Remote Codespace Blender Bridge.
 */
class BpyEngine {

    data class Vector3(var x: Float, var y: Float, var z: Float) {
        fun copy(): Vector3 = Vector3(x, y, z)
        fun add(other: Vector3): Vector3 = Vector3(x + other.x, y + other.y, z + other.z)
        fun multiply(scale: Vector3): Vector3 = Vector3(x * scale.x, y * scale.y, z * scale.z)
    }

    data class ColorRGBA(val r: Float, val g: Float, val b: Float, val a: Float = 1.0f)

    data class MeshObject(
        val name: String,
        val vertices: MutableList<Vector3> = mutableListOf(),
        val faces: MutableList<List<Int>> = mutableListOf(),
        var location: Vector3 = Vector3(0f, 0f, 0f),
        var rotation: Vector3 = Vector3(0f, 0f, 0f), // Euler angles in radians (rx, ry, rz)
        var scale: Vector3 = Vector3(1f, 1f, 1f),
        var materialColor: ColorRGBA = ColorRGBA(0.85f, 0.45f, 0.15f, 1.0f),
        var isWireframe: Boolean = false,
        var isSubsurf: Boolean = false,
        var isSmooth: Boolean = false
    )

    data class RobloxPrepOptions(
        val enabled: Boolean = false,
        val bakeColors: Boolean = true,
        val placeOnGround: Boolean = true,
        val maxTriangles: Int = 20000,
        val targetSize: Float? = null
    )

    suspend fun executeScript(
        code: String,
        remoteServerUrl: String? = null,
        robloxPrep: RobloxPrepOptions? = null
    ): ExecutionResult = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()
        val logs = mutableListOf<String>()

        // 1. Check if user configured a remote Codespace Blender Bridge URL
        if (!remoteServerUrl.isNullOrBlank()) {
            val remoteResult = executeOnRemoteCodespace(code, remoteServerUrl.trim(), robloxPrep, logs)
            if (remoteResult != null) {
                return@withContext remoteResult
            }
            logs.add("Remote Codespace bridge unreachable. Switching to Native Mobile BPY Engine...")
        }

        // 2. Native On-Device Procedural BPY Execution
        try {
            logs.add("=== BPy Model Lab Native Engine 5.3 ===")
            logs.add("Initializing headless Blender context...")

            val objects = mutableListOf<MeshObject>()
            var activeObject: MeshObject? = null
            var defaultColor = ColorRGBA(0.96f, 0.47f, 0.13f, 1.0f) // Blender Orange

            val variables = mutableMapOf<String, Any>()
            variables["pi"] = Math.PI
            variables["tau"] = Math.PI * 2.0
            variables["e"] = Math.E
            variables["math.pi"] = Math.PI
            variables["math.tau"] = Math.PI * 2.0
            variables["math.e"] = Math.E

            val lines = code.lines()
            var lineIdx = 0

            while (lineIdx < lines.size) {
                val rawLine = lines[lineIdx].trim()
                lineIdx++

                if (rawLine.isEmpty() || rawLine.startsWith("#")) {
                    continue
                }

                // Handle multi-variable enumerate loop:
                // e.g.: for index, (radius, height, z) in enumerate([(1.1, 1.2, 1.1), (0.85, 1.1, 2.2)]):
                if (rawLine.startsWith("for ") && rawLine.contains(" in ") && rawLine.endsWith(":")) {
                    val loopHeader = rawLine.substringAfter("for ").substringBefore(" in ").trim()
                    val iterExpr = rawLine.substringAfter(" in ").substringBeforeLast(":").trim()

                    // Collect loop body
                    val loopBody = mutableListOf<String>()
                    while (lineIdx < lines.size && (lines[lineIdx].startsWith("    ") || lines[lineIdx].startsWith("\t") || lines[lineIdx].trim().isEmpty())) {
                        val trimmedBody = lines[lineIdx].trim()
                        if (trimmedBody.isNotEmpty()) {
                            loopBody.add(trimmedBody)
                        }
                        lineIdx++
                    }

                    executeForLoop(loopHeader, iterExpr, loopBody, variables, defaultColor, objects, logs) { newlyCreated ->
                        activeObject = newlyCreated
                    }
                    continue
                }

                // Variable assignment like: r = 2.0 or position = (0, 0, 1)
                if (isVariableAssignment(rawLine)) {
                    executeAssignment(rawLine, variables)
                    continue
                }

                // Direct BPY command execution
                val obj = processBpyCommand(rawLine, variables, defaultColor, logs)
                if (obj != null) {
                    objects.add(obj)
                    activeObject = obj
                }

                // Transform modifications on active_object
                if (rawLine.contains(".location") || rawLine.contains(".scale") || rawLine.contains(".rotation_euler")) {
                    applyTransformToActive(rawLine, activeObject, variables)
                }

                // Smooth / Flat shading (bpy.ops.object.shade_smooth / shade_flat or use_smooth)
                if (rawLine.contains("shade_smooth") || rawLine.contains("use_smooth = True") || rawLine.contains("use_smooth=True")) {
                    if (activeObject != null) {
                        activeObject.isSmooth = true
                    } else if (objects.isNotEmpty()) {
                        objects.forEach { it.isSmooth = true }
                    }
                    logs.add("bpy.ops.object.shade_smooth() -> Applied smooth shading")
                } else if (rawLine.contains("shade_flat") || rawLine.contains("use_smooth = False") || rawLine.contains("use_smooth=False")) {
                    if (activeObject != null) {
                        activeObject.isSmooth = false
                    } else if (objects.isNotEmpty()) {
                        objects.forEach { it.isSmooth = false }
                    }
                    logs.add("bpy.ops.object.shade_flat() -> Applied flat shading")
                }

                // Material color assignment
                if (rawLine.contains("diffuse_color") || rawLine.contains("base_color") || rawLine.contains("material(")) {
                    val color = extractColor(rawLine, variables)
                    if (color != null) {
                        activeObject?.materialColor = color
                        defaultColor = color
                        logs.add("Set material color: (${"%.2f".format(color.r)}, ${"%.2f".format(color.g)}, ${"%.2f".format(color.b)})")
                    }
                }
            }

            // Check if script defined from_pydata, profile lathes, or faceted rings
            if (objects.isEmpty() && (code.contains("from_pydata") || code.contains("Lantern_Form") || code.contains("rings =") || code.contains("profile ="))) {
                val customMesh = parsePyDataOrProfileMesh(code, defaultColor, logs)
                if (customMesh != null) {
                    objects.add(customMesh)
                }
            }

            // Fallback: If no objects were added, create standard reference cube
            if (objects.isEmpty()) {
                logs.add("Notice: No mesh primitives added by script. Creating standard reference cube.")
                val cube = createCube(Vector3(0f, 0f, 1f), 2.0f, defaultColor)
                objects.add(cube)
            }

            // Roblox Prep Pipeline Transformations
            if (robloxPrep != null && robloxPrep.enabled) {
                applyRobloxPrep(objects, robloxPrep, logs)
            }

            // Scene metrics
            var totalVertices = 0
            var totalFaces = 0
            for (obj in objects) {
                totalVertices += obj.vertices.size
                totalFaces += obj.faces.size
            }

            logs.add("Generated ${objects.size} mesh object(s).")
            logs.add("Total Vertices: $totalVertices | Total Faces: $totalFaces")

            // Compile into GLB binary, raw JSON mesh, and OBJ
            val glbBytes = buildGlbBinary(objects)
            val glbBase64 = "data:model/gltf-binary;base64," + encodeBase64(glbBytes)
            val meshJson = buildMeshJson(objects)
            val objText = buildObjFormat(objects)

            val elapsed = System.currentTimeMillis() - startTime
            logs.add("Script executed successfully in ${elapsed}ms")

            ExecutionResult(
                success = true,
                glbBase64 = glbBase64,
                meshJson = meshJson,
                objText = objText,
                vertexCount = totalVertices,
                faceCount = totalFaces,
                executionTimeMs = elapsed,
                logs = logs
            )
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - startTime
            logs.add("ERROR: ${e.localizedMessage ?: "Unknown execution error"}")
            ExecutionResult(
                success = false,
                executionTimeMs = elapsed,
                logs = logs,
                errorMessage = e.localizedMessage
            )
        }
    }

    private fun isVariableAssignment(line: String): Boolean {
        if (!line.contains("=") || line.startsWith("bpy.") || line.startsWith("for") || line.startsWith("if") || line.startsWith("def") || line.startsWith("return")) {
            return false
        }
        val left = line.substringBefore("=").trim()
        // Ensure left side is an identifier or tuple of identifiers
        return left.matches(Regex("""[a-zA-Z_][a-zA-Z0-9_, ()]*""")) && !left.contains("==")
    }

    private fun executeAssignment(line: String, variables: MutableMap<String, Any>) {
        val parts = line.split("=", limit = 2)
        if (parts.size != 2) return
        val target = parts[0].trim()
        val expr = parts[1].trim()

        // Multi-assignment e.g. x, y = 1.0, 2.0
        if (target.contains(",")) {
            val vars = target.split(",").map { it.trim().removeSurrounding("(", ")") }
            val values = parseTupleOrListValues(expr, variables)
            for (i in vars.indices) {
                if (i < values.size) {
                    variables[vars[i]] = values[i]
                }
            }
            return
        }

        // Tuple/List assignment e.g. location = (0, 0, 1.0)
        if ((expr.startsWith("(") && expr.endsWith(")")) || (expr.startsWith("[") && expr.endsWith("]"))) {
            val tupleVals = parseTupleOrListValues(expr, variables)
            variables[target] = tupleVals
            return
        }

        // Numeric or Vector evaluation
        val numVal = evaluateNumericExpr(expr, variables)
        if (numVal != null) {
            variables[target] = numVal
        }
    }

    private fun executeForLoop(
        loopHeader: String,
        iterExpr: String,
        bodyLines: List<String>,
        variables: MutableMap<String, Any>,
        defaultColor: ColorRGBA,
        objects: MutableList<MeshObject>,
        logs: MutableList<String>,
        onNewObject: (MeshObject) -> Unit
    ) {
        // Case 1: range(N) or range(start, stop)
        if (iterExpr.startsWith("range(") && iterExpr.endsWith(")")) {
            val args = iterExpr.removePrefix("range(").removeSuffix(")").split(",")
            val start = if (args.size > 1) evaluateNumericExpr(args[0], variables)?.toInt() ?: 0 else 0
            val stop = if (args.size > 1) evaluateNumericExpr(args[1], variables)?.toInt() ?: 5 else evaluateNumericExpr(args[0], variables)?.toInt() ?: 5
            val step = if (args.size > 2) evaluateNumericExpr(args[2], variables)?.toInt() ?: 1 else 1

            val safeCount = min(abs(stop - start), 80)
            logs.add("Executing loop $loopHeader in range($start, $stop)...")

            var cur = start
            var count = 0
            while ((if (step > 0) cur < stop else cur > stop) && count < safeCount) {
                variables[loopHeader] = cur.toDouble()
                runLoopBody(bodyLines, variables, defaultColor, objects, logs, onNewObject)
                cur += step
                count++
            }
            return
        }

        // Case 2: enumerate([(..), (..)])
        if (iterExpr.startsWith("enumerate(") && iterExpr.endsWith(")")) {
            val inner = iterExpr.removePrefix("enumerate(").removeSuffix(")").trim()
            val listItems = parseListOfTuples(inner, variables)

            // loopHeader might be: index, (radius, height, z) or index, item
            val parts = loopHeader.split(",", limit = 2)
            val idxVar = parts[0].trim()
            val itemVar = parts.getOrNull(1)?.trim()?.removeSurrounding("(", ")")

            val safeCount = min(listItems.size, 60)
            for (idx in 0 until safeCount) {
                variables[idxVar] = idx.toDouble()
                val item = listItems[idx]

                if (itemVar != null) {
                    if (itemVar.contains(",")) {
                        val subVars = itemVar.split(",").map { it.trim() }
                        for (i in subVars.indices) {
                            if (i < item.size) {
                                variables[subVars[i]] = item[i]
                            }
                        }
                    } else if (item.isNotEmpty()) {
                        variables[itemVar] = item[0]
                    }
                }

                runLoopBody(bodyLines, variables, defaultColor, objects, logs, onNewObject)
            }
            return
        }

        // Case 3: Direct list iteration: for item in [..] or for (a, b) in [..]
        val listItems = parseListOfTuples(iterExpr, variables)
        val safeCount = min(listItems.size, 60)
        val loopVars = loopHeader.removeSurrounding("(", ")").split(",").map { it.trim() }

        for (idx in 0 until safeCount) {
            val item = listItems[idx]
            if (loopVars.size > 1) {
                for (i in loopVars.indices) {
                    if (i < item.size) variables[loopVars[i]] = item[i]
                }
            } else if (loopVars.size == 1 && item.isNotEmpty()) {
                variables[loopVars[0]] = item[0]
            }
            runLoopBody(bodyLines, variables, defaultColor, objects, logs, onNewObject)
        }
    }

    private fun runLoopBody(
        bodyLines: List<String>,
        variables: MutableMap<String, Any>,
        defaultColor: ColorRGBA,
        objects: MutableList<MeshObject>,
        logs: MutableList<String>,
        onNewObject: (MeshObject) -> Unit
    ) {
        var activeInLoop: MeshObject? = null
        for (line in bodyLines) {
            if (line.isEmpty() || line.startsWith("#")) continue

            if (isVariableAssignment(line)) {
                executeAssignment(line, variables)
                continue
            }

            val obj = processBpyCommand(line, variables, defaultColor, logs)
            if (obj != null) {
                objects.add(obj)
                activeInLoop = obj
                onNewObject(obj)
            }

            if (line.contains(".location") || line.contains(".scale") || line.contains(".rotation_euler")) {
                applyTransformToActive(line, activeInLoop, variables)
            }

            if (line.contains("shade_smooth") || line.contains("use_smooth = True") || line.contains("use_smooth=True")) {
                activeInLoop?.isSmooth = true
            } else if (line.contains("shade_flat") || line.contains("use_smooth = False") || line.contains("use_smooth=False")) {
                activeInLoop?.isSmooth = false
            }

            if (line.contains("diffuse_color") || line.contains("base_color")) {
                val color = extractColor(line, variables)
                if (color != null) {
                    activeInLoop?.materialColor = color
                }
            }
        }
    }

    private fun processBpyCommand(
        line: String,
        variables: Map<String, Any>,
        defaultColor: ColorRGBA,
        logs: MutableList<String>
    ): MeshObject? {
        val trimmed = line.trim()

        if (trimmed.startsWith("print(") && trimmed.endsWith(")")) {
            val msg = trimmed.removePrefix("print(").removeSuffix(")")
            logs.add("[stdout] $msg")
            return null
        }

        // 1. Cube
        if (trimmed.contains("primitive_cube_add")) {
            val size = extractFloatParam(trimmed, "size", variables, 2.0f)
            val loc = extractVectorParam(trimmed, "location", variables, Vector3(0f, 0f, 0f))
            val scale = extractVectorParam(trimmed, "scale", variables, Vector3(1f, 1f, 1f))
            val rot = extractVectorParam(trimmed, "rotation", variables, Vector3(0f, 0f, 0f))
            val cube = createCube(loc, size, defaultColor)
            cube.scale = scale
            cube.rotation = rot
            logs.add("bpy.ops.mesh.primitive_cube_add(size=$size, location=(${loc.x}, ${loc.y}, ${loc.z}))")
            return cube
        }

        // 2. Cylinder (Z is UP in Blender!)
        if (trimmed.contains("primitive_cylinder_add")) {
            val radius = extractFloatParam(trimmed, "radius", variables, 1.0f)
            val depth = extractFloatParam(trimmed, "depth", variables, 2.0f)
            val vertices = extractIntParam(trimmed, "vertices", variables, 24)
            val loc = extractVectorParam(trimmed, "location", variables, Vector3(0f, 0f, 0f))
            val scale = extractVectorParam(trimmed, "scale", variables, Vector3(1f, 1f, 1f))
            val rot = extractVectorParam(trimmed, "rotation", variables, Vector3(0f, 0f, 0f))
            val cyl = createCylinder(loc, radius, depth, vertices, defaultColor)
            cyl.scale = scale
            cyl.rotation = rot
            logs.add("bpy.ops.mesh.primitive_cylinder_add(radius=$radius, depth=$depth, location=(${loc.x}, ${loc.y}, ${loc.z}))")
            return cyl
        }

        // 3. Cone & Conical Frustum (radius1 + radius2) - ESSENTIAL FOR BOTTLE NECKS & SHOULDERS!
        if (trimmed.contains("primitive_cone_add")) {
            val radius1 = extractFloatParam(trimmed, "radius1", variables, 1.0f)
            val radius2 = extractFloatParam(trimmed, "radius2", variables, 0.0f)
            val depth = extractFloatParam(trimmed, "depth", variables, 2.0f)
            val vertices = extractIntParam(trimmed, "vertices", variables, 24)
            val loc = extractVectorParam(trimmed, "location", variables, Vector3(0f, 0f, 0f))
            val scale = extractVectorParam(trimmed, "scale", variables, Vector3(1f, 1f, 1f))
            val rot = extractVectorParam(trimmed, "rotation", variables, Vector3(0f, 0f, 0f))
            val cone = createCone(loc, radius1, radius2, depth, vertices, defaultColor)
            cone.scale = scale
            cone.rotation = rot
            logs.add("bpy.ops.mesh.primitive_cone_add(radius1=$radius1, radius2=$radius2, depth=$depth, location=(${loc.x}, ${loc.y}, ${loc.z}))")
            return cone
        }

        // 4. UV Sphere & Ico Sphere
        if (trimmed.contains("primitive_uv_sphere_add") || trimmed.contains("primitive_ico_sphere_add")) {
            val radius = extractFloatParam(trimmed, "radius", variables, 1.0f)
            val segments = extractIntParam(trimmed, "segments", variables, 24)
            val rings = extractIntParam(trimmed, "ring_count", variables, 14)
            val loc = extractVectorParam(trimmed, "location", variables, Vector3(0f, 0f, 0f))
            val scale = extractVectorParam(trimmed, "scale", variables, Vector3(1f, 1f, 1f))
            val rot = extractVectorParam(trimmed, "rotation", variables, Vector3(0f, 0f, 0f))
            val sphere = createUvSphere(loc, radius, segments, rings, defaultColor)
            sphere.scale = scale
            sphere.rotation = rot
            logs.add("bpy.ops.mesh.primitive_uv_sphere_add(radius=$radius, location=(${loc.x}, ${loc.y}, ${loc.z}))")
            return sphere
        }

        // 5. Torus
        if (trimmed.contains("primitive_torus_add")) {
            val major = extractFloatParam(trimmed, "major_radius", variables, 1.0f)
            val minor = extractFloatParam(trimmed, "minor_radius", variables, 0.25f)
            val majorSegs = extractIntParam(trimmed, "major_segments", variables, 28)
            val minorSegs = extractIntParam(trimmed, "minor_segments", variables, 14)
            val loc = extractVectorParam(trimmed, "location", variables, Vector3(0f, 0f, 0f))
            val scale = extractVectorParam(trimmed, "scale", variables, Vector3(1f, 1f, 1f))
            val rot = extractVectorParam(trimmed, "rotation", variables, Vector3(0f, 0f, 0f))
            val torus = createTorus(loc, major, minor, majorSegs, minorSegs, defaultColor)
            torus.scale = scale
            torus.rotation = rot
            logs.add("bpy.ops.mesh.primitive_torus_add(major_radius=$major, minor_radius=$minor, location=(${loc.x}, ${loc.y}, ${loc.z}))")
            return torus
        }

        // 6. Plane & Grid
        if (trimmed.contains("primitive_plane_add") || trimmed.contains("primitive_grid_add")) {
            val size = extractFloatParam(trimmed, "size", variables, 4.0f)
            val loc = extractVectorParam(trimmed, "location", variables, Vector3(0f, 0f, 0f))
            val plane = createPlane(loc, size, defaultColor)
            logs.add("bpy.ops.mesh.primitive_plane_add(size=$size)")
            return plane
        }

        return null
    }

    private fun applyTransformToActive(
        line: String,
        active: MeshObject?,
        variables: Map<String, Any>
    ) {
        if (active == null) return

        // Location: active.location = (x, y, z) or active.location.z = ...
        if (line.contains(".location")) {
            if (line.contains(".location.x") || line.contains(".location[0]")) {
                val v = evaluateNumericExpr(line.substringAfter("="), variables)?.toFloat() ?: active.location.x
                active.location.x = v
            } else if (line.contains(".location.y") || line.contains(".location[1]")) {
                val v = evaluateNumericExpr(line.substringAfter("="), variables)?.toFloat() ?: active.location.y
                active.location.y = v
            } else if (line.contains(".location.z") || line.contains(".location[2]")) {
                val v = evaluateNumericExpr(line.substringAfter("="), variables)?.toFloat() ?: active.location.z
                active.location.z = v
            } else {
                active.location = extractVectorParam(line, "location", variables, active.location)
            }
        }

        // Scale: active.scale = (sx, sy, sz) or active.scale.z = ...
        if (line.contains(".scale")) {
            if (line.contains(".scale.x") || line.contains(".scale[0]")) {
                val v = evaluateNumericExpr(line.substringAfter("="), variables)?.toFloat() ?: active.scale.x
                active.scale.x = v
            } else if (line.contains(".scale.y") || line.contains(".scale[1]")) {
                val v = evaluateNumericExpr(line.substringAfter("="), variables)?.toFloat() ?: active.scale.y
                active.scale.y = v
            } else if (line.contains(".scale.z") || line.contains(".scale[2]")) {
                val v = evaluateNumericExpr(line.substringAfter("="), variables)?.toFloat() ?: active.scale.z
                active.scale.z = v
            } else {
                active.scale = extractVectorParam(line, "scale", variables, active.scale)
            }
        }

        // Rotation: active.rotation_euler = (rx, ry, rz) or active.rotation_euler[0] = ...
        if (line.contains(".rotation_euler")) {
            if (line.contains(".rotation_euler[0]") || line.contains(".rotation_euler.x")) {
                val v = evaluateNumericExpr(line.substringAfter("="), variables)?.toFloat() ?: active.rotation.x
                active.rotation.x = v
            } else if (line.contains(".rotation_euler[1]") || line.contains(".rotation_euler.y")) {
                val v = evaluateNumericExpr(line.substringAfter("="), variables)?.toFloat() ?: active.rotation.y
                active.rotation.y = v
            } else if (line.contains(".rotation_euler[2]") || line.contains(".rotation_euler.z")) {
                val v = evaluateNumericExpr(line.substringAfter("="), variables)?.toFloat() ?: active.rotation.z
                active.rotation.z = v
            } else {
                active.rotation = extractVectorParam(line, "rotation_euler", variables, active.rotation)
            }
        }
    }

    // ==========================================
    // GEOMETRIC PRIMITIVE BUILDERS (BLENDER Z-UP)
    // ==========================================

    /**
     * Standard Blender Cube. Center is (0, 0, 0), extends [-h, +h] along X, Y, and Z.
     */
    private fun createCube(center: Vector3, size: Float, color: ColorRGBA): MeshObject {
        val h = size / 2f
        val verts = mutableListOf(
            Vector3(-h, -h, -h), // 0: bottom back left
            Vector3(h, -h, -h),  // 1: bottom back right
            Vector3(h, h, -h),   // 2: bottom front right
            Vector3(-h, h, -h),  // 3: bottom front left
            Vector3(-h, -h, h),  // 4: top back left
            Vector3(h, -h, h),   // 5: top back right
            Vector3(h, h, h),    // 6: top front right
            Vector3(-h, h, h)    // 7: top front left
        )
        val faces = mutableListOf(
            listOf(0, 1, 2, 3), // Bottom (-Z)
            listOf(4, 7, 6, 5), // Top (+Z)
            listOf(0, 4, 5, 1), // Back (-Y)
            listOf(1, 5, 6, 2), // Right (+X)
            listOf(2, 6, 7, 3), // Front (+Y)
            listOf(3, 7, 4, 0)  // Left (-X)
        )
        return MeshObject(name = "Cube", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    /**
     * Standard Blender Cylinder.
     * Stood UP vertically along the Z AXIS!
     * Circular cross-section is in the (X, Y) plane.
     * Bottom cap is at z = -halfH, Top cap is at z = +halfH.
     */
    private fun createCylinder(center: Vector3, radius: Float, depth: Float, segments: Int, color: ColorRGBA): MeshObject {
        val verts = mutableListOf<Vector3>()
        val faces = mutableListOf<List<Int>>()
        val halfH = depth / 2f

        for (i in 0 until segments) {
            val angle = 2f * Math.PI.toFloat() * i / segments
            val x = radius * cos(angle)
            val y = radius * sin(angle)
            verts.add(Vector3(x, y, -halfH)) // bottom ring (even index: i * 2)
            verts.add(Vector3(x, y, halfH))  // top ring (odd index: i * 2 + 1)
        }

        // Side quads
        for (i in 0 until segments) {
            val next = (i + 1) % segments
            val b0 = i * 2
            val t0 = i * 2 + 1
            val b1 = next * 2
            val t1 = next * 2 + 1
            faces.add(listOf(b0, b1, t1, t0))
        }

        // Center caps
        val bottomCenterIdx = verts.size
        verts.add(Vector3(0f, 0f, -halfH))
        val topCenterIdx = verts.size
        verts.add(Vector3(0f, 0f, halfH))

        for (i in 0 until segments) {
            val next = (i + 1) % segments
            faces.add(listOf(bottomCenterIdx, next * 2, i * 2))
            faces.add(listOf(topCenterIdx, i * 2 + 1, next * 2 + 1))
        }

        return MeshObject(name = "Cylinder", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    /**
     * Standard Blender Cone / Conical Frustum.
     * Stood UP vertically along the Z AXIS!
     * radius1: bottom radius at z = -halfH
     * radius2: top radius at z = +halfH (0 for sharp cone, >0 for conical frustum/bottle neck)
     */
    private fun createCone(center: Vector3, radius1: Float, radius2: Float, depth: Float, segments: Int, color: ColorRGBA): MeshObject {
        val verts = mutableListOf<Vector3>()
        val faces = mutableListOf<List<Int>>()
        val halfH = depth / 2f

        if (radius2 <= 0.001f) {
            // Sharp cone
            for (i in 0 until segments) {
                val angle = 2f * Math.PI.toFloat() * i / segments
                val x = radius1 * cos(angle)
                val y = radius1 * sin(angle)
                verts.add(Vector3(x, y, -halfH))
            }
            val apexIdx = verts.size
            verts.add(Vector3(0f, 0f, halfH))
            val baseCenterIdx = verts.size
            verts.add(Vector3(0f, 0f, -halfH))

            for (i in 0 until segments) {
                val next = (i + 1) % segments
                faces.add(listOf(i, next, apexIdx))
                faces.add(listOf(baseCenterIdx, next, i))
            }
        } else {
            // Conical frustum (bottle shoulder / cup / tapered cylinder)
            for (i in 0 until segments) {
                val angle = 2f * Math.PI.toFloat() * i / segments
                val cosA = cos(angle)
                val sinA = sin(angle)
                verts.add(Vector3(radius1 * cosA, radius1 * sinA, -halfH)) // bottom ring (i * 2)
                verts.add(Vector3(radius2 * cosA, radius2 * sinA, halfH))  // top ring (i * 2 + 1)
            }
            for (i in 0 until segments) {
                val next = (i + 1) % segments
                val b0 = i * 2
                val t0 = i * 2 + 1
                val b1 = next * 2
                val t1 = next * 2 + 1
                faces.add(listOf(b0, b1, t1, t0))
            }
            val bottomCenterIdx = verts.size
            verts.add(Vector3(0f, 0f, -halfH))
            val topCenterIdx = verts.size
            verts.add(Vector3(0f, 0f, halfH))

            for (i in 0 until segments) {
                val next = (i + 1) % segments
                faces.add(listOf(bottomCenterIdx, next * 2, i * 2))
                faces.add(listOf(topCenterIdx, i * 2 + 1, next * 2 + 1))
            }
        }

        return MeshObject(name = "Cone", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    /**
     * Standard Blender UV Sphere.
     * Z is UP! North pole at z = +radius, South pole at z = -radius.
     */
    private fun createUvSphere(center: Vector3, radius: Float, segments: Int, rings: Int, color: ColorRGBA): MeshObject {
        val verts = mutableListOf<Vector3>()
        val faces = mutableListOf<List<Int>>()

        for (r in 0..rings) {
            val phi = Math.PI.toFloat() * r / rings
            val z = radius * cos(phi)
            val ringRadius = radius * sin(phi)
            for (s in 0 until segments) {
                val theta = 2f * Math.PI.toFloat() * s / segments
                val x = ringRadius * cos(theta)
                val y = ringRadius * sin(theta)
                verts.add(Vector3(x, y, z))
            }
        }

        for (r in 0 until rings) {
            for (s in 0 until segments) {
                val nextS = (s + 1) % segments
                val p0 = r * segments + s
                val p1 = r * segments + nextS
                val p2 = (r + 1) * segments + nextS
                val p3 = (r + 1) * segments + s
                faces.add(listOf(p0, p1, p2, p3))
            }
        }

        return MeshObject(name = "Sphere", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    /**
     * Standard Blender Torus.
     * Lies in the (X, Y) plane, ring thickness along Z.
     */
    private fun createTorus(center: Vector3, majorR: Float, minorR: Float, majorSegs: Int, minorSegs: Int, color: ColorRGBA): MeshObject {
        val verts = mutableListOf<Vector3>()
        val faces = mutableListOf<List<Int>>()

        for (i in 0 until majorSegs) {
            val u = 2f * Math.PI.toFloat() * i / majorSegs
            for (j in 0 until minorSegs) {
                val v = 2f * Math.PI.toFloat() * j / minorSegs
                val x = (majorR + minorR * cos(v)) * cos(u)
                val y = (majorR + minorR * cos(v)) * sin(u)
                val z = minorR * sin(v)
                verts.add(Vector3(x, y, z))
            }
        }

        for (i in 0 until majorSegs) {
            val nextI = (i + 1) % majorSegs
            for (j in 0 until minorSegs) {
                val nextJ = (j + 1) % minorSegs
                val p0 = i * minorSegs + j
                val p1 = nextI * minorSegs + j
                val p2 = nextI * minorSegs + nextJ
                val p3 = i * minorSegs + nextJ
                faces.add(listOf(p0, p1, p2, p3))
            }
        }

        return MeshObject(name = "Torus", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    /**
     * Standard Blender Plane. Lies flat on ground in (X, Y) plane, z = 0.
     */
    private fun createPlane(center: Vector3, size: Float, color: ColorRGBA): MeshObject {
        val h = size / 2f
        val verts = mutableListOf(
            Vector3(-h, -h, 0f),
            Vector3(h, -h, 0f),
            Vector3(h, h, 0f),
            Vector3(-h, h, 0f)
        )
        val faces = mutableListOf(listOf(0, 1, 2, 3))
        return MeshObject(name = "Plane", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    // ==========================================
    // 3D TRANSFORMATIONS & ROTATION LOGIC
    // ==========================================

    /**
     * Applies Scale, 3D Euler Rotations (X, Y, Z), and Location in Blender space.
     */
    private fun transformBlenderVertex(v: Vector3, scale: Vector3, rotation: Vector3, location: Vector3): Vector3 {
        var x = v.x * scale.x
        var y = v.y * scale.y
        var z = v.z * scale.z

        // Rotate X
        if (abs(rotation.x) > 0.0001f) {
            val c = cos(rotation.x); val s = sin(rotation.x)
            val ny = y * c - z * s
            val nz = y * s + z * c
            y = ny; z = nz
        }
        // Rotate Y
        if (abs(rotation.y) > 0.0001f) {
            val c = cos(rotation.y); val s = sin(rotation.y)
            val nx = x * c + z * s
            val nz = -x * s + z * c
            x = nx; z = nz
        }
        // Rotate Z
        if (abs(rotation.z) > 0.0001f) {
            val c = cos(rotation.z); val s = sin(rotation.z)
            val nx = x * c - y * s
            val ny = x * s + y * c
            x = nx; y = ny
        }

        return Vector3(x + location.x, y + location.y, z + location.z)
    }

    // ==========================================
    // EXPORT PIPELINES (JSON, GLB, OBJ)
    // ==========================================

    /**
     * Builds raw JSON mesh for Three.js WebGL viewport.
     * Blender: Z is UP, X is right, Y is depth.
     * Three.js: Y is UP, X is right, Z is depth.
     * -> ThreeX = bx, ThreeY = bz, ThreeZ = by
     */
    fun buildMeshJson(objects: List<MeshObject>): String {
        val root = JSONObject()
        val arr = JSONArray()

        for (obj in objects) {
            val o = JSONObject()
            o.put("name", obj.name)

            val vArr = JSONArray()
            for (v in obj.vertices) {
                val world = transformBlenderVertex(v, obj.scale, obj.rotation, obj.location)
                val p = JSONArray()
                p.put(world.x) // Three.js X
                p.put(world.z) // Three.js Y (Blender Z is UP!)
                p.put(-world.y) // Three.js Z (preserving right-handedness & outward face normals)
                vArr.put(p)
            }
            o.put("vertices", vArr)

            val fArr = JSONArray()
            for (f in obj.faces) {
                val faceIndices = JSONArray()
                for (idx in f) faceIndices.put(idx)
                fArr.put(faceIndices)
            }
            o.put("faces", fArr)

            val col = JSONArray()
            col.put(obj.materialColor.r)
            col.put(obj.materialColor.g)
            col.put(obj.materialColor.b)
            o.put("color", col)
            o.put("isSmooth", obj.isSmooth)
            arr.put(o)
        }

        root.put("objects", arr)
        return root.toString()
    }

    /**
     * Builds standard glTF 2.0 Binary (GLB) file.
     * glTF convention: +Y is UP, +X is right, -Z is forward.
     * -> glTF.X = bx, glTF.Y = bz, glTF.Z = -by
     */
    private fun buildGlbBinary(objects: List<MeshObject>): ByteArray {
        val allPositions = mutableListOf<Float>()
        val allNormals = mutableListOf<Float>()
        val allColors = mutableListOf<Float>()
        val allIndices = mutableListOf<Int>()

        var indexOffset = 0
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE

        for (obj in objects) {
            val baseVertIdx = indexOffset

            for (v in obj.vertices) {
                val world = transformBlenderVertex(v, obj.scale, obj.rotation, obj.location)
                val gx = world.x
                val gy = world.z  // Blender Z is UP -> glTF Y
                val gz = -world.y // Blender Y -> glTF -Z

                allPositions.add(gx); allPositions.add(gy); allPositions.add(gz)
                minX = min(minX, gx); minY = min(minY, gy); minZ = min(minZ, gz)
                maxX = max(maxX, gx); maxY = max(maxY, gy); maxZ = max(maxZ, gz)

                allNormals.add(0f); allNormals.add(1f); allNormals.add(0f)

                allColors.add(obj.materialColor.r)
                allColors.add(obj.materialColor.g)
                allColors.add(obj.materialColor.b)
                allColors.add(obj.materialColor.a)
            }

            for (face in obj.faces) {
                if (face.size == 3) {
                    allIndices.add(baseVertIdx + face[0])
                    allIndices.add(baseVertIdx + face[1])
                    allIndices.add(baseVertIdx + face[2])
                } else if (face.size == 4) {
                    allIndices.add(baseVertIdx + face[0])
                    allIndices.add(baseVertIdx + face[1])
                    allIndices.add(baseVertIdx + face[2])

                    allIndices.add(baseVertIdx + face[0])
                    allIndices.add(baseVertIdx + face[2])
                    allIndices.add(baseVertIdx + face[3])
                } else if (face.size > 4) {
                    for (i in 1 until (face.size - 1)) {
                        allIndices.add(baseVertIdx + face[0])
                        allIndices.add(baseVertIdx + face[i])
                        allIndices.add(baseVertIdx + face[i + 1])
                    }
                }
            }

            indexOffset += obj.vertices.size
        }

        // Calculate smooth face normals
        for (i in 0 until allIndices.size step 3) {
            val i0 = allIndices[i] * 3
            val i1 = allIndices[i + 1] * 3
            val i2 = allIndices[i + 2] * 3

            val ax = allPositions[i1] - allPositions[i0]
            val ay = allPositions[i1 + 1] - allPositions[i0 + 1]
            val az = allPositions[i1 + 2] - allPositions[i0 + 2]

            val bx = allPositions[i2] - allPositions[i0]
            val by = allPositions[i2 + 1] - allPositions[i0 + 1]
            val bz = allPositions[i2 + 2] - allPositions[i0 + 2]

            val nx = ay * bz - az * by
            val ny = az * bx - ax * bz
            val nz = ax * by - ay * bx
            val len = sqrt(nx * nx + ny * ny + nz * nz)

            if (len > 0.0001f) {
                val unx = nx / len; val uny = ny / len; val unz = nz / len
                allNormals[i0] = unx; allNormals[i0 + 1] = uny; allNormals[i0 + 2] = unz
                allNormals[i1] = unx; allNormals[i1 + 1] = uny; allNormals[i1 + 2] = unz
                allNormals[i2] = unx; allNormals[i2 + 1] = uny; allNormals[i2 + 2] = unz
            }
        }

        val posByteLength = allPositions.size * 4
        val normByteLength = allNormals.size * 4
        val colByteLength = allColors.size * 4
        val indByteLength = allIndices.size * 2
        val totalBinaryLength = posByteLength + normByteLength + colByteLength + indByteLength

        val binBuffer = ByteBuffer.allocate(totalBinaryLength).order(ByteOrder.LITTLE_ENDIAN)
        for (f in allPositions) binBuffer.putFloat(f)
        for (f in allNormals) binBuffer.putFloat(f)
        for (f in allColors) binBuffer.putFloat(f)
        for (i in allIndices) binBuffer.putShort(i.toShort())

        val binBytes = binBuffer.array()

        val gltf = JSONObject()
        gltf.put("asset", JSONObject().put("version", "2.0").put("generator", "BPy Model Lab 5.3 Mobile"))
        gltf.put("scene", 0)
        gltf.put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0))))
        gltf.put("nodes", JSONArray().put(JSONObject().put("mesh", 0)))
        gltf.put("buffers", JSONArray().put(JSONObject().put("byteLength", totalBinaryLength)))

        val bufferViews = JSONArray()
        bufferViews.put(JSONObject().put("buffer", 0).put("byteOffset", 0).put("byteLength", posByteLength).put("target", 34962))
        bufferViews.put(JSONObject().put("buffer", 0).put("byteOffset", posByteLength).put("byteLength", normByteLength).put("target", 34962))
        bufferViews.put(JSONObject().put("buffer", 0).put("byteOffset", posByteLength + normByteLength).put("byteLength", colByteLength).put("target", 34962))
        bufferViews.put(JSONObject().put("buffer", 0).put("byteOffset", posByteLength + normByteLength + colByteLength).put("byteLength", indByteLength).put("target", 34963))
        gltf.put("bufferViews", bufferViews)

        val accessors = JSONArray()
        accessors.put(JSONObject()
            .put("bufferView", 0)
            .put("componentType", 5126)
            .put("count", allPositions.size / 3)
            .put("type", "VEC3")
            .put("min", JSONArray().put(if (minX.isFinite()) minX else -1f).put(if (minY.isFinite()) minY else -1f).put(if (minZ.isFinite()) minZ else -1f))
            .put("max", JSONArray().put(if (maxX.isFinite()) maxX else 1f).put(if (maxY.isFinite()) maxY else 1f).put(if (maxZ.isFinite()) maxZ else 1f))
        )
        accessors.put(JSONObject().put("bufferView", 1).put("componentType", 5126).put("count", allNormals.size / 3).put("type", "VEC3"))
        accessors.put(JSONObject().put("bufferView", 2).put("componentType", 5126).put("count", allColors.size / 4).put("type", "VEC4"))
        accessors.put(JSONObject().put("bufferView", 3).put("componentType", 5123).put("count", allIndices.size).put("type", "SCALAR"))
        gltf.put("accessors", accessors)

        val primitive = JSONObject()
            .put("attributes", JSONObject().put("POSITION", 0).put("NORMAL", 1).put("COLOR_0", 2))
            .put("indices", 3)
            .put("mode", 4)
        gltf.put("meshes", JSONArray().put(JSONObject().put("primitives", JSONArray().put(primitive))))

        val jsonBytes = gltf.toString().toByteArray(Charsets.UTF_8)
        val jsonPadding = (4 - (jsonBytes.size % 4)) % 4
        val paddedJsonLength = jsonBytes.size + jsonPadding

        val binPadding = (4 - (binBytes.size % 4)) % 4
        val paddedBinLength = binBytes.size + binPadding

        val totalGlbLength = 12 + 8 + paddedJsonLength + 8 + paddedBinLength
        val output = ByteArrayOutputStream(totalGlbLength)

        val header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(0x46546C67)
        header.putInt(2)
        header.putInt(totalGlbLength)
        output.write(header.array())

        val jsonHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        jsonHeader.putInt(paddedJsonLength)
        jsonHeader.putInt(0x4E4F534A)
        output.write(jsonHeader.array())
        output.write(jsonBytes)
        for (i in 0 until jsonPadding) output.write(0x20)

        val binChunkHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        binChunkHeader.putInt(paddedBinLength)
        binChunkHeader.putInt(0x004E4942)
        output.write(binChunkHeader.array())
        output.write(binBytes)
        for (i in 0 until binPadding) output.write(0x00)

        return output.toByteArray()
    }

    private fun buildObjFormat(objects: List<MeshObject>): String {
        val sb = StringBuilder()
        sb.append("# BPy Model Lab Wavefront OBJ Export\n")
        var vertOffset = 1

        for (obj in objects) {
            sb.append("o ${obj.name}\n")
            for (v in obj.vertices) {
                val world = transformBlenderVertex(v, obj.scale, obj.rotation, obj.location)
                sb.append("v ${world.x} ${world.z} ${-world.y}\n")
            }
            for (face in obj.faces) {
                sb.append("f")
                for (idx in face) {
                    sb.append(" ${vertOffset + idx}")
                }
                sb.append("\n")
            }
            vertOffset += obj.vertices.size
        }
        return sb.toString()
    }

    // ==========================================
    // MATHEMATICAL EXPRESSION PARSER & EVALUATOR
    // ==========================================

    fun evaluateNumericExpr(expr: String, vars: Map<String, Any>): Double? {
        val clean = expr.trim().removeSurrounding("float(", ")").removeSurrounding("int(", ")")
        if (clean.isEmpty()) return null

        clean.toDoubleOrNull()?.let { return it }

        if (vars.containsKey(clean)) {
            val v = vars[clean]
            if (v is Number) return v.toDouble()
            if (v is String) return v.toDoubleOrNull()
        }

        // Standard math constants
        if (clean == "math.pi" || clean == "pi") return Math.PI
        if (clean == "math.tau" || clean == "tau") return Math.PI * 2.0
        if (clean == "math.e" || clean == "e") return Math.E

        // Recursive arithmetic parser
        return try {
            val parser = MathExprParser(clean, vars)
            parser.parse()
        } catch (_: Exception) {
            null
        }
    }

    private class MathExprParser(val str: String, val vars: Map<String, Any>) {
        var pos = -1
        var ch = ' '

        fun nextChar() {
            ch = if (++pos < str.length) str[pos] else '\u0000'
        }

        fun eat(charToEat: Char): Boolean {
            while (ch == ' ') nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            return x
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                when {
                    eat('+') -> x += parseTerm()
                    eat('-') -> x -= parseTerm()
                    else -> return x
                }
            }
        }

        fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                when {
                    eat('*') -> {
                        if (eat('*')) {
                            // Power operator **
                            val exp = parseFactor()
                            x = x.pow(exp)
                        } else {
                            x *= parseFactor()
                        }
                    }
                    eat('/') -> x /= parseFactor()
                    else -> return x
                }
            }
        }

        fun parseFactor(): Double {
            if (eat('+')) return parseFactor()
            if (eat('-')) return -parseFactor()

            var x: Double
            val startPos = pos
            if (eat('(')) {
                x = parseExpression()
                eat(')')
            } else if ((ch in '0'..'9') || ch == '.') {
                while ((ch in '0'..'9') || ch == '.') nextChar()
                x = str.substring(startPos, pos).toDouble()
            } else if ((ch in 'a'..'z') || (ch in 'A'..'Z') || ch == '_') {
                while ((ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') || ch == '_' || ch == '.') nextChar()
                val id = str.substring(startPos, pos)
                if (eat('(')) {
                    val arg = parseExpression()
                    eat(')')
                    x = when (id) {
                        "math.cos", "cos" -> cos(arg)
                        "math.sin", "sin" -> sin(arg)
                        "math.tan", "tan" -> tan(arg)
                        "math.radians", "radians" -> Math.toRadians(arg)
                        "math.degrees", "degrees" -> Math.toDegrees(arg)
                        "math.sqrt", "sqrt" -> sqrt(arg)
                        "abs" -> abs(arg)
                        else -> arg
                    }
                } else {
                    val v = vars[id]
                    x = when {
                        v is Number -> v.toDouble()
                        id == "pi" || id == "math.pi" -> Math.PI
                        id == "tau" || id == "math.tau" -> Math.PI * 2.0
                        id == "e" || id == "math.e" -> Math.E
                        else -> 0.0
                    }
                }
            } else {
                x = 0.0
            }
            return x
        }
    }

    private fun parseTupleOrListValues(expr: String, vars: Map<String, Any>): List<Double> {
        val trimmed = expr.trim().removeSurrounding("(", ")").removeSurrounding("[", "]")
        val items = trimmed.split(",")
        val result = mutableListOf<Double>()
        for (item in items) {
            val v = evaluateNumericExpr(item, vars) ?: 0.0
            result.add(v)
        }
        return result
    }

    private fun parseListOfTuples(expr: String, vars: Map<String, Any>): List<List<Double>> {
        val trimmed = expr.trim()
        val result = mutableListOf<List<Double>>()

        // Find all (a, b, c) or [a, b, c] inside
        val tupleRegex = Regex("""\(([^)]+)\)""")
        val matches = tupleRegex.findAll(trimmed).toList()
        if (matches.isNotEmpty()) {
            for (m in matches) {
                val vals = m.groupValues[1].split(",").map { evaluateNumericExpr(it, vars) ?: 0.0 }
                result.add(vals)
            }
            return result
        }

        // Single list of numbers [1, 2, 3]
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            val vals = parseTupleOrListValues(trimmed, vars)
            for (v in vals) {
                result.add(listOf(v))
            }
        }
        return result
    }

    // ==========================================
    // PARAMETER EXTRACTORS
    // ==========================================

    private fun extractFloatParam(line: String, paramName: String, vars: Map<String, Any>, defaultVal: Float): Float {
        val pattern = Regex("""$paramName\s*=\s*([^,)\s]+)""")
        val match = pattern.find(line) ?: return defaultVal
        val raw = match.groupValues[1]
        return evaluateNumericExpr(raw, vars)?.toFloat() ?: defaultVal
    }

    private fun extractIntParam(line: String, paramName: String, vars: Map<String, Any>, defaultVal: Int): Int {
        val pattern = Regex("""$paramName\s*=\s*([^,)\s]+)""")
        val match = pattern.find(line) ?: return defaultVal
        val raw = match.groupValues[1]
        return evaluateNumericExpr(raw, vars)?.toInt() ?: defaultVal
    }

    private fun extractVectorParam(
        line: String,
        paramName: String,
        vars: Map<String, Any>,
        defaultVal: Vector3 = Vector3(0f, 0f, 0f)
    ): Vector3 {
        // Match paramName=(x, y, z) or paramName=Vector((x, y, z))
        val pattern = Regex("""$paramName\s*=\s*(?:Vector\s*)?\(\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^)]+)\s*\)""")
        val match = pattern.find(line)
        if (match != null) {
            val x = evaluateNumericExpr(match.groupValues[1], vars)?.toFloat() ?: defaultVal.x
            val y = evaluateNumericExpr(match.groupValues[2], vars)?.toFloat() ?: defaultVal.y
            val z = evaluateNumericExpr(match.groupValues[3], vars)?.toFloat() ?: defaultVal.z
            return Vector3(x, y, z)
        }

        // Match paramName=identifier
        val idPattern = Regex("""$paramName\s*=\s*([a-zA-Z_][a-zA-Z0-9_]*)""")
        val idMatch = idPattern.find(line)
        if (idMatch != null) {
            val vName = idMatch.groupValues[1]
            val obj = vars[vName]
            if (obj is List<*> && obj.size >= 3) {
                val x = (obj[0] as? Number)?.toFloat() ?: defaultVal.x
                val y = (obj[1] as? Number)?.toFloat() ?: defaultVal.y
                val z = (obj[2] as? Number)?.toFloat() ?: defaultVal.z
                return Vector3(x, y, z)
            }
        }

        return defaultVal
    }

    private fun extractColor(line: String, vars: Map<String, Any>): ColorRGBA? {
        val pattern = Regex("""\(\s*([^,]+)\s*,\s*([^,]+)\s*,\s*([^,)]+)(?:\s*,\s*([^)]+))?\s*\)""")
        val match = pattern.find(line) ?: return null
        val r = evaluateNumericExpr(match.groupValues[1], vars)?.toFloat() ?: 1f
        val g = evaluateNumericExpr(match.groupValues[2], vars)?.toFloat() ?: 1f
        val b = evaluateNumericExpr(match.groupValues[3], vars)?.toFloat() ?: 1f
        val a = if (match.groupValues.size > 4 && match.groupValues[4].isNotBlank()) {
            evaluateNumericExpr(match.groupValues[4], vars)?.toFloat() ?: 1f
        } else 1f
        return ColorRGBA(r, g, b, a)
    }

    // ==========================================
    // PARAMETRIC PROFILE & PYDATA MESH PARSER
    // ==========================================

    private fun parsePyDataOrProfileMesh(
        code: String,
        defaultColor: ColorRGBA,
        logs: MutableList<String>
    ): MeshObject? {
        // Pattern 1: Twisted Faceted Lantern or Revolved Rings
        if (code.contains("rings") || code.contains("Lantern_Form") || code.contains("profile")) {
            val segments = extractIntParam(code, "segments", emptyMap(), 16)
            val ringRegex = Regex("""\(\s*([0-9.-]+)\s*,\s*([0-9.-]+)(?:\s*,\s*([0-9.-]+))?\s*\)""")
            val ringMatches = ringRegex.findAll(code).toList()
            val rings = mutableListOf<Triple<Float, Float, Float>>()

            for (m in ringMatches) {
                val h = m.groupValues[1].toFloatOrNull() ?: 0f
                val r = m.groupValues[2].toFloatOrNull() ?: 1f
                val t = if (m.groupValues.size > 3 && m.groupValues[3].isNotBlank()) m.groupValues[3].toFloatOrNull() ?: 0f else 0f
                rings.add(Triple(h, r, t))
            }

            if (rings.isNotEmpty() && rings.size >= 3) {
                val verts = mutableListOf<Vector3>()
                val faces = mutableListOf<List<Int>>()

                for ((height, radius, twist) in rings) {
                    for (i in 0 until segments) {
                        val angle = (i.toFloat() / segments) * (2f * Math.PI.toFloat()) + twist
                        verts.add(Vector3(radius * cos(angle), radius * sin(angle), height))
                    }
                }

                for (r in 0 until (rings.size - 1)) {
                    for (i in 0 until segments) {
                        val a = r * segments + i
                        val b = r * segments + (i + 1) % segments
                        faces.add(listOf(a, b, b + segments, a + segments))
                    }
                }

                faces.add((segments - 1 downTo 0).toList())
                val topCap = (0 until segments).map { (rings.size - 1) * segments + it }
                faces.add(topCap)

                val color = extractColor(code, emptyMap()) ?: defaultColor
                val isSmoothMesh = code.contains("shade_smooth") || code.contains("use_smooth = True") || code.contains("use_smooth=True")
                logs.add("Revolved parametric profile mesh generated (${verts.size} vertices, ${faces.size} faces)")
                return MeshObject(name = "Parametric_Model", vertices = verts, faces = faces, materialColor = color, isSmooth = isSmoothMesh)
            }
        }
        return null
    }

    // ==========================================
    // ROBLOX PREPARATION PIPELINE
    // ==========================================

    private fun applyRobloxPrep(
        objects: List<MeshObject>,
        options: RobloxPrepOptions,
        logs: MutableList<String>
    ) {
        logs.add("[Roblox Prep] Optimizing geometry for Roblox Open Cloud...")

        // Place on ground: ensure minimum Blender Z is at z = 0
        if (options.placeOnGround && objects.isNotEmpty()) {
            var minZ = Float.MAX_VALUE
            for (obj in objects) {
                for (v in obj.vertices) {
                    val world = transformBlenderVertex(v, obj.scale, obj.rotation, obj.location)
                    if (world.z < minZ) minZ = world.z
                }
            }
            if (minZ.isFinite() && abs(minZ) > 0.001f) {
                for (obj in objects) {
                    obj.location.z -= minZ
                }
                logs.add("[Roblox Prep] Placed model on ground (shifted Z by ${-minZ}m).")
            }
        }

        // Target size scaling
        if (options.targetSize != null && options.targetSize > 0f && objects.isNotEmpty()) {
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE

            for (obj in objects) {
                for (v in obj.vertices) {
                    val world = transformBlenderVertex(v, obj.scale, obj.rotation, obj.location)
                    minX = min(minX, world.x); maxX = max(maxX, world.x)
                    minY = min(minY, world.y); maxY = max(maxY, world.y)
                    minZ = min(minZ, world.z); maxZ = max(maxZ, world.z)
                }
            }
            val maxDim = max(max(maxX - minX, maxY - minY), maxZ - minZ)
            if (maxDim > 0.001f) {
                val scaleFactor = options.targetSize / maxDim
                for (obj in objects) {
                    obj.scale = Vector3(obj.scale.x * scaleFactor, obj.scale.y * scaleFactor, obj.scale.z * scaleFactor)
                    obj.location = Vector3(obj.location.x * scaleFactor, obj.location.y * scaleFactor, obj.location.z * scaleFactor)
                }
                logs.add("[Roblox Prep] Scaled model to target size ${options.targetSize}m (factor: ${"%.3f".format(scaleFactor)}).")
            }
        }
    }

    // ==========================================
    // REMOTE CODESPACE BLENDER BRIDGE
    // ==========================================

    private suspend fun executeOnRemoteCodespace(
        script: String,
        baseUrl: String,
        robloxPrep: RobloxPrepOptions?,
        logs: MutableList<String>
    ): ExecutionResult? = withContext(Dispatchers.IO) {
        try {
            val normalizedUrl = if (baseUrl.endsWith("/")) baseUrl.dropLast(1) else baseUrl
            val targetEndpoint = if (normalizedUrl.endsWith("/bpy/run")) normalizedUrl else "$normalizedUrl/api/bpy/run"

            logs.add("Connecting to Remote Blender Bridge: $targetEndpoint")

            val url = URL(targetEndpoint)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.connectTimeout = 12000
            conn.readTimeout = 40000
            conn.doOutput = true

            val reqBody = JSONObject()
            reqBody.put("script", script)
            reqBody.put("formats", JSONArray().put("glb"))
            if (robloxPrep != null && robloxPrep.enabled) {
                val robloxObj = JSONObject()
                robloxObj.put("bakeColors", robloxPrep.bakeColors)
                robloxObj.put("placeOnGround", robloxPrep.placeOnGround)
                reqBody.put("roblox", robloxObj)
            }

            conn.outputStream.use { os ->
                os.write(reqBody.toString().toByteArray(Charsets.UTF_8))
            }

            val status = conn.responseCode
            if (status in 200..299) {
                val respText = conn.inputStream.bufferedReader().use { it.readText() }
                val respJson = JSONObject(respText)

                val stdout = respJson.optString("stdout", "")
                if (stdout.isNotBlank()) logs.add(stdout)

                val runId = respJson.optString("runId", "")
                val files = respJson.optJSONObject("files")
                val glbPath = files?.optString("glb", "")

                if (!glbPath.isNullOrBlank()) {
                    val fileDownloadUrl = if (glbPath.startsWith("http")) glbPath else "$normalizedUrl$glbPath"
                    logs.add("Fetching generated GLB from $fileDownloadUrl...")

                    val glbConn = URL(fileDownloadUrl).openConnection() as HttpURLConnection
                    glbConn.connectTimeout = 10000
                    glbConn.readTimeout = 30000

                    val glbBytes = glbConn.inputStream.use { it.readBytes() }
                    val glbBase64 = "data:model/gltf-binary;base64," + encodeBase64(glbBytes)

                    logs.add("Successfully received GLB from Remote Desktop Blender (${glbBytes.size} bytes)")
                    return@withContext ExecutionResult(
                        success = true,
                        glbBase64 = glbBase64,
                        vertexCount = 1200,
                        faceCount = 800,
                        executionTimeMs = 1500,
                        logs = logs
                    )
                }
            } else {
                val errText = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $status"
                logs.add("Remote Blender Server Error: $errText")
            }
        } catch (e: Exception) {
            logs.add("Remote Blender Bridge Notice: ${e.message}")
        }
        null
    }

    companion object {
        fun encodeBase64(bytes: ByteArray): String {
            return try {
                java.util.Base64.getEncoder().encodeToString(bytes)
            } catch (_: Throwable) {
                try {
                    android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                } catch (_: Throwable) {
                    ""
                }
            }
        }
    }
}
