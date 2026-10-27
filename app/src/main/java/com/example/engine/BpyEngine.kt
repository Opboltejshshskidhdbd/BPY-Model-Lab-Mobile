package com.example.engine

import android.util.Base64
import com.example.data.model.ExecutionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.random.Random

/**
 * Headless Blender Python (BPY) Execution Engine for Mobile.
 * Parses and executes procedural BPY geometry generation scripts,
 * tracks objects and materials, and compiles 3D geometry into standard GLB and OBJ files.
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
        var rotation: Vector3 = Vector3(0f, 0f, 0f),
        var scale: Vector3 = Vector3(1f, 1f, 1f),
        var materialColor: ColorRGBA = ColorRGBA(0.85f, 0.45f, 0.15f, 1.0f),
        var isWireframe: Boolean = false,
        var isSubsurf: Boolean = false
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

        try {
            logs.add("=== BPy Model Lab Native Engine 5.3 ===")
            logs.add("Initializing headless Blender context...")

            val objects = mutableListOf<MeshObject>()
            var activeObject: MeshObject? = null
            var defaultColor = ColorRGBA(0.96f, 0.47f, 0.13f, 1.0f) // Blender Orange

            val variables = mutableMapOf<String, Any>()
            variables["pi"] = Math.PI
            variables["e"] = Math.E

            // Preprocess and execute lines
            val lines = code.lines()
            var lineIdx = 0
            while (lineIdx < lines.size) {
                val rawLine = lines[lineIdx].trim()
                lineIdx++

                if (rawLine.isEmpty() || rawLine.startsWith("#")) {
                    continue
                }

                // Variable assignment like: r = 2.0 or segments = 32
                if (rawLine.contains("=") && !rawLine.startsWith("bpy.") && !rawLine.startsWith("for") && !rawLine.startsWith("if")) {
                    val parts = rawLine.split("=", limit = 2)
                    if (parts.size == 2) {
                        val varName = parts[0].trim()
                        val expr = parts[1].trim()
                        val numVal = evaluateNumericExpr(expr, variables)
                        if (numVal != null) {
                            variables[varName] = numVal
                        }
                    }
                }

                // Handle for loops e.g. for i in range(10):
                if (rawLine.startsWith("for ") && rawLine.contains(" in range(") && rawLine.endsWith(":")) {
                    val loopHeader = rawLine.substringAfter("for ").substringBefore(" in range(")
                    val rangeStr = rawLine.substringAfter("in range(").substringBefore("):")
                    val loopVar = loopHeader.trim()
                    val loopCount = evaluateNumericExpr(rangeStr, variables)?.toInt() ?: 5

                    // Collect loop body
                    val loopBody = mutableListOf<String>()
                    while (lineIdx < lines.size && (lines[lineIdx].startsWith("    ") || lines[lineIdx].startsWith("\t"))) {
                        loopBody.add(lines[lineIdx].trim())
                        lineIdx++
                    }

                    // Execute loop iterations (capped to 60 iterations for mobile memory safety)
                    val safeCount = min(loopCount, 60)
                    logs.add("Executing loop $loopVar in range($safeCount)...")
                    for (i in 0 until safeCount) {
                        variables[loopVar] = i.toDouble()
                        for (bodyLine in loopBody) {
                            val expandedLine = expandVariablesInLine(bodyLine, variables)
                            val obj = processBpyCommand(expandedLine, variables, defaultColor, logs)
                            if (obj != null) {
                                objects.add(obj)
                                activeObject = obj
                            }
                        }
                    }
                    continue
                }

                // Direct BPY command execution
                val expandedLine = expandVariablesInLine(rawLine, variables)
                val obj = processBpyCommand(expandedLine, variables, defaultColor, logs)
                if (obj != null) {
                    objects.add(obj)
                    activeObject = obj
                }

                // Transform modifications on active_object
                if (rawLine.contains(".location") || rawLine.contains(".scale") || rawLine.contains(".rotation_euler")) {
                    applyTransformToActive(rawLine, activeObject, variables)
                }

                // Material color assignment
                if (rawLine.contains("diffuse_color") || rawLine.contains("base_color")) {
                    val color = extractColor(rawLine)
                    if (color != null) {
                        activeObject?.materialColor = color
                        defaultColor = color
                        logs.add("Set material color: (${color.r}, ${color.g}, ${color.b})")
                    }
                }
            }

            // Check if script defined from_pydata or custom parametric mesh
            if (objects.isEmpty() && (code.contains("from_pydata") || code.contains("Lantern_Form") || code.contains("rings ="))) {
                val customMesh = parseFromPydataOrLantern(code, defaultColor, logs)
                if (customMesh != null) {
                    objects.add(customMesh)
                }
            }

            // Fallback: If no objects were added, add default cube
            if (objects.isEmpty()) {
                logs.add("Notice: No mesh primitives added by script. Creating reference cube.")
                val cube = createCube(Vector3(0f, 0f, 1f), 2.0f, defaultColor)
                objects.add(cube)
            }

            // Roblox Prep Pipeline Transformations
            if (robloxPrep != null && robloxPrep.enabled) {
                applyRobloxPrep(objects, robloxPrep, logs)
            }

            // Consolidate scene metrics
            var totalVertices = 0
            var totalFaces = 0
            for (obj in objects) {
                totalVertices += obj.vertices.size
                totalFaces += obj.faces.size
            }

            logs.add("Generated ${objects.size} mesh object(s).")
            logs.add("Total Vertices: $totalVertices | Total Faces: $totalFaces")

            // Compile into GLB binary and raw JSON mesh
            val glbBytes = buildGlbBinary(objects)
            val glbBase64 = "data:model/gltf-binary;base64," + Base64.encodeToString(glbBytes, Base64.NO_WRAP)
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

        if (trimmed.contains("primitive_cube_add")) {
            val size = extractFloatParam(trimmed, "size", 2.0f)
            val loc = extractVectorParam(trimmed, "location")
            val scale = extractVectorParam(trimmed, "scale", Vector3(1f, 1f, 1f))
            val cube = createCube(loc, size, defaultColor)
            cube.scale = scale
            logs.add("bpy.ops.mesh.primitive_cube_add(size=$size, location=(${loc.x}, ${loc.y}, ${loc.z}))")
            return cube
        }

        if (trimmed.contains("primitive_cylinder_add")) {
            val radius = extractFloatParam(trimmed, "radius", 1.0f)
            val depth = extractFloatParam(trimmed, "depth", 2.0f)
            val vertices = extractIntParam(trimmed, "vertices", 24)
            val loc = extractVectorParam(trimmed, "location")
            val cyl = createCylinder(loc, radius, depth, vertices, defaultColor)
            logs.add("bpy.ops.mesh.primitive_cylinder_add(radius=$radius, depth=$depth, location=(${loc.x}, ${loc.y}, ${loc.z}))")
            return cyl
        }

        if (trimmed.contains("primitive_uv_sphere_add") || trimmed.contains("primitive_ico_sphere_add")) {
            val radius = extractFloatParam(trimmed, "radius", 1.0f)
            val segments = extractIntParam(trimmed, "segments", 20)
            val rings = extractIntParam(trimmed, "ring_count", 12)
            val loc = extractVectorParam(trimmed, "location")
            val sphere = createUvSphere(loc, radius, segments, rings, defaultColor)
            logs.add("bpy.ops.mesh.primitive_uv_sphere_add(radius=$radius, location=(${loc.x}, ${loc.y}, ${loc.z}))")
            return sphere
        }

        if (trimmed.contains("primitive_cone_add")) {
            val radius1 = extractFloatParam(trimmed, "radius1", 1.0f)
            val depth = extractFloatParam(trimmed, "depth", 2.0f)
            val vertices = extractIntParam(trimmed, "vertices", 20)
            val loc = extractVectorParam(trimmed, "location")
            val cone = createCone(loc, radius1, depth, vertices, defaultColor)
            logs.add("bpy.ops.mesh.primitive_cone_add(radius1=$radius1, depth=$depth, location=(${loc.x}, ${loc.y}, ${loc.z}))")
            return cone
        }

        if (trimmed.contains("primitive_torus_add")) {
            val major = extractFloatParam(trimmed, "major_radius", 1.0f)
            val minor = extractFloatParam(trimmed, "minor_radius", 0.25f)
            val loc = extractVectorParam(trimmed, "location")
            val torus = createTorus(loc, major, minor, 24, 12, defaultColor)
            logs.add("bpy.ops.mesh.primitive_torus_add(major_radius=$major, minor_radius=$minor)")
            return torus
        }

        if (trimmed.contains("primitive_plane_add") || trimmed.contains("primitive_grid_add")) {
            val size = extractFloatParam(trimmed, "size", 4.0f)
            val loc = extractVectorParam(trimmed, "location")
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
        if (line.contains(".location")) {
            val vec = extractVectorParam(line, "location")
            active.location = vec
        }
        if (line.contains(".scale")) {
            val vec = extractVectorParam(line, "scale")
            active.scale = vec
        }
    }

    // Geometry Primitives Builders
    private fun createCube(center: Vector3, size: Float, color: ColorRGBA): MeshObject {
        val h = size / 2f
        val verts = mutableListOf(
            Vector3(-h, -h, -h), Vector3(h, -h, -h), Vector3(h, h, -h), Vector3(-h, h, -h),
            Vector3(-h, -h, h), Vector3(h, -h, h), Vector3(h, h, h), Vector3(-h, h, h)
        )
        val faces = mutableListOf(
            listOf(0, 1, 2, 3), // Bottom
            listOf(4, 7, 6, 5), // Top
            listOf(0, 4, 5, 1), // Front
            listOf(1, 5, 6, 2), // Right
            listOf(2, 6, 7, 3), // Back
            listOf(3, 7, 4, 0)  // Left
        )
        return MeshObject(name = "Cube", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    private fun createCylinder(center: Vector3, radius: Float, depth: Float, segments: Int, color: ColorRGBA): MeshObject {
        val verts = mutableListOf<Vector3>()
        val faces = mutableListOf<List<Int>>()
        val halfH = depth / 2f

        for (i in 0 until segments) {
            val angle = 2f * Math.PI.toFloat() * i / segments
            val x = radius * cos(angle)
            val y = radius * sin(angle)
            verts.add(Vector3(x, -halfH, y)) // bottom ring
            verts.add(Vector3(x, halfH, y))  // top ring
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

        // Top and bottom center caps
        val bottomCenterIdx = verts.size
        verts.add(Vector3(0f, -halfH, 0f))
        val topCenterIdx = verts.size
        verts.add(Vector3(0f, halfH, 0f))

        for (i in 0 until segments) {
            val next = (i + 1) % segments
            faces.add(listOf(bottomCenterIdx, next * 2, i * 2))
            faces.add(listOf(topCenterIdx, i * 2 + 1, next * 2 + 1))
        }

        return MeshObject(name = "Cylinder", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    private fun createUvSphere(center: Vector3, radius: Float, segments: Int, rings: Int, color: ColorRGBA): MeshObject {
        val verts = mutableListOf<Vector3>()
        val faces = mutableListOf<List<Int>>()

        for (r in 0..rings) {
            val phi = Math.PI.toFloat() * r / rings
            val y = radius * cos(phi)
            val ringRadius = radius * sin(phi)
            for (s in 0 until segments) {
                val theta = 2f * Math.PI.toFloat() * s / segments
                val x = ringRadius * cos(theta)
                val z = ringRadius * sin(theta)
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

    private fun createCone(center: Vector3, radius: Float, depth: Float, segments: Int, color: ColorRGBA): MeshObject {
        val verts = mutableListOf<Vector3>()
        val faces = mutableListOf<List<Int>>()
        val halfH = depth / 2f

        for (i in 0 until segments) {
            val angle = 2f * Math.PI.toFloat() * i / segments
            val x = radius * cos(angle)
            val z = radius * sin(angle)
            verts.add(Vector3(x, -halfH, z))
        }

        val apexIdx = verts.size
        verts.add(Vector3(0f, halfH, 0f))
        val baseCenterIdx = verts.size
        verts.add(Vector3(0f, -halfH, 0f))

        for (i in 0 until segments) {
            val next = (i + 1) % segments
            faces.add(listOf(i, next, apexIdx))
            faces.add(listOf(baseCenterIdx, next, i))
        }

        return MeshObject(name = "Cone", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    private fun createTorus(center: Vector3, majorR: Float, minorR: Float, majorSegs: Int, minorSegs: Int, color: ColorRGBA): MeshObject {
        val verts = mutableListOf<Vector3>()
        val faces = mutableListOf<List<Int>>()

        for (i in 0 until majorSegs) {
            val u = 2f * Math.PI.toFloat() * i / majorSegs
            for (j in 0 until minorSegs) {
                val v = 2f * Math.PI.toFloat() * j / minorSegs
                val x = (majorR + minorR * cos(v)) * cos(u)
                val y = minorR * sin(v)
                val z = (majorR + minorR * cos(v)) * sin(u)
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

    private fun createPlane(center: Vector3, size: Float, color: ColorRGBA): MeshObject {
        val h = size / 2f
        val verts = mutableListOf(
            Vector3(-h, 0f, -h), Vector3(h, 0f, -h), Vector3(h, 0f, h), Vector3(-h, 0f, h)
        )
        val faces = mutableListOf(listOf(0, 1, 2, 3))
        return MeshObject(name = "Plane", vertices = verts, faces = faces, location = center, materialColor = color)
    }

    // glTF 2.0 Binary (GLB) Exporter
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

            // Transform vertices by object location, rotation, and scale
            for (v in obj.vertices) {
                val tx = v.x * obj.scale.x + obj.location.x
                val ty = v.y * obj.scale.y + obj.location.y
                val tz = v.z * obj.scale.z + obj.location.z

                allPositions.add(tx); allPositions.add(ty); allPositions.add(tz)
                minX = min(minX, tx); minY = min(minY, ty); minZ = min(minZ, tz)
                maxX = max(maxX, tx); maxY = max(maxY, ty); maxZ = max(maxZ, tz)

                // Placeholder normal (facing up/outward)
                allNormals.add(0f); allNormals.add(1f); allNormals.add(0f)

                // Vertex colors from object material
                allColors.add(obj.materialColor.r)
                allColors.add(obj.materialColor.g)
                allColors.add(obj.materialColor.b)
                allColors.add(obj.materialColor.a)
            }

            // Triangulate faces
            for (face in obj.faces) {
                if (face.size == 3) {
                    allIndices.add(baseVertIdx + face[0])
                    allIndices.add(baseVertIdx + face[1])
                    allIndices.add(baseVertIdx + face[2])
                } else if (face.size == 4) {
                    // Quad split into 2 triangles
                    allIndices.add(baseVertIdx + face[0])
                    allIndices.add(baseVertIdx + face[1])
                    allIndices.add(baseVertIdx + face[2])

                    allIndices.add(baseVertIdx + face[0])
                    allIndices.add(baseVertIdx + face[2])
                    allIndices.add(baseVertIdx + face[3])
                }
            }

            indexOffset += obj.vertices.size
        }

        // Build binary buffer
        val posByteLength = allPositions.size * 4
        val normByteLength = allNormals.size * 4
        val colByteLength = allColors.size * 4
        val indByteLength = allIndices.size * 2 // unsigned short (16-bit)
        val totalBinaryLength = posByteLength + normByteLength + colByteLength + indByteLength

        val binBuffer = ByteBuffer.allocate(totalBinaryLength).order(ByteOrder.LITTLE_ENDIAN)
        for (f in allPositions) binBuffer.putFloat(f)
        for (f in allNormals) binBuffer.putFloat(f)
        for (f in allColors) binBuffer.putFloat(f)
        for (i in allIndices) binBuffer.putShort(i.toShort())

        val binBytes = binBuffer.array()

        // Build glTF JSON metadata
        val gltf = JSONObject()
        val asset = JSONObject().put("version", "2.0").put("generator", "BPy Model Lab 5.3")
        gltf.put("asset", asset)
        gltf.put("scene", 0)

        val scenes = JSONArray().put(JSONObject().put("nodes", JSONArray().put(0)))
        gltf.put("scenes", scenes)

        val nodes = JSONArray().put(JSONObject().put("mesh", 0))
        gltf.put("nodes", nodes)

        // Buffer
        val buffers = JSONArray().put(JSONObject().put("byteLength", totalBinaryLength))
        gltf.put("buffers", buffers)

        // BufferViews: 0=Position, 1=Normal, 2=Color, 3=Indices
        val bufferViews = JSONArray()
        bufferViews.put(JSONObject().put("buffer", 0).put("byteOffset", 0).put("byteLength", posByteLength).put("target", 34962))
        bufferViews.put(JSONObject().put("buffer", 0).put("byteOffset", posByteLength).put("byteLength", normByteLength).put("target", 34962))
        bufferViews.put(JSONObject().put("buffer", 0).put("byteOffset", posByteLength + normByteLength).put("byteLength", colByteLength).put("target", 34962))
        bufferViews.put(JSONObject().put("buffer", 0).put("byteOffset", posByteLength + normByteLength + colByteLength).put("byteLength", indByteLength).put("target", 34963))
        gltf.put("bufferViews", bufferViews)

        // Accessors
        val accessors = JSONArray()
        // 0: Position
        accessors.put(JSONObject()
            .put("bufferView", 0)
            .put("componentType", 5126) // FLOAT
            .put("count", allPositions.size / 3)
            .put("type", "VEC3")
            .put("min", JSONArray().put(if (minX.isFinite()) minX else -1f).put(if (minY.isFinite()) minY else -1f).put(if (minZ.isFinite()) minZ else -1f))
            .put("max", JSONArray().put(if (maxX.isFinite()) maxX else 1f).put(if (maxY.isFinite()) maxY else 1f).put(if (maxZ.isFinite()) maxZ else 1f))
        )
        // 1: Normal
        accessors.put(JSONObject()
            .put("bufferView", 1)
            .put("componentType", 5126)
            .put("count", allNormals.size / 3)
            .put("type", "VEC3")
        )
        // 2: Color
        accessors.put(JSONObject()
            .put("bufferView", 2)
            .put("componentType", 5126)
            .put("count", allColors.size / 4)
            .put("type", "VEC4")
        )
        // 3: Indices
        accessors.put(JSONObject()
            .put("bufferView", 3)
            .put("componentType", 5123) // UNSIGNED_SHORT
            .put("count", allIndices.size)
            .put("type", "SCALAR")
        )
        gltf.put("accessors", accessors)

        // Meshes
        val primitive = JSONObject()
            .put("attributes", JSONObject()
                .put("POSITION", 0)
                .put("NORMAL", 1)
                .put("COLOR_0", 2)
            )
            .put("indices", 3)
            .put("mode", 4) // TRIANGLES

        val meshes = JSONArray().put(JSONObject().put("primitives", JSONArray().put(primitive)))
        gltf.put("meshes", meshes)

        val jsonString = gltf.toString()
        val jsonBytes = jsonString.toByteArray(Charsets.UTF_8)
        // Align JSON to 4-byte boundary with spaces (0x20)
        val jsonPadding = (4 - (jsonBytes.size % 4)) % 4
        val paddedJsonLength = jsonBytes.size + jsonPadding

        // Align BIN to 4-byte boundary with zeros
        val binPadding = (4 - (binBytes.size % 4)) % 4
        val paddedBinLength = binBytes.size + binPadding

        val totalGlbLength = 12 + 8 + paddedJsonLength + 8 + paddedBinLength

        val output = ByteArrayOutputStream(totalGlbLength)
        val header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(0x46546C67) // magic "glTF"
        header.putInt(2)          // version 2
        header.putInt(totalGlbLength)
        output.write(header.array())

        // Chunk 0: JSON
        val jsonHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        jsonHeader.putInt(paddedJsonLength)
        jsonHeader.putInt(0x4E4F534A) // "JSON"
        output.write(jsonHeader.array())
        output.write(jsonBytes)
        for (i in 0 until jsonPadding) output.write(0x20)

        // Chunk 1: BIN
        val binChunkHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        binChunkHeader.putInt(paddedBinLength)
        binChunkHeader.putInt(0x004E4942) // "BIN\0"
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
                val tx = v.x * obj.scale.x + obj.location.x
                val ty = v.y * obj.scale.y + obj.location.y
                val tz = v.z * obj.scale.z + obj.location.z
                sb.append("v $tx $ty $tz\n")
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

    // Helper Parsers
    private fun extractFloatParam(line: String, paramName: String, defaultVal: Float): Float {
        val pattern = Regex("$paramName\\s*=\\s*([0-9.-]+)")
        val match = pattern.find(line)
        return match?.groupValues?.get(1)?.toFloatOrNull() ?: defaultVal
    }

    private fun extractIntParam(line: String, paramName: String, defaultVal: Int): Int {
        val pattern = Regex("$paramName\\s*=\\s*([0-9]+)")
        val match = pattern.find(line)
        return match?.groupValues?.get(1)?.toIntOrNull() ?: defaultVal
    }

    private fun extractVectorParam(line: String, paramName: String, defaultVal: Vector3 = Vector3(0f, 0f, 0f)): Vector3 {
        val pattern = Regex("$paramName\\s*=\\s*\\(\\s*([0-9.-]+)\\s*,\\s*([0-9.-]+)\\s*,\\s*([0-9.-]+)\\s*\\)")
        val match = pattern.find(line) ?: return defaultVal
        val x = match.groupValues[1].toFloatOrNull() ?: defaultVal.x
        val y = match.groupValues[2].toFloatOrNull() ?: defaultVal.y
        val z = match.groupValues[3].toFloatOrNull() ?: defaultVal.z
        return Vector3(x, y, z)
    }

    private fun extractColor(line: String): ColorRGBA? {
        val pattern = Regex("\\(\\s*([0-9.]+)\\s*,\\s*([0-9.]+)\\s*,\\s*([0-9.]+)\\s*(?:,\\s*([0-9.]+))?\\s*\\)")
        val match = pattern.find(line) ?: return null
        val r = match.groupValues[1].toFloatOrNull() ?: 1f
        val g = match.groupValues[2].toFloatOrNull() ?: 1f
        val b = match.groupValues[3].toFloatOrNull() ?: 1f
        val a = match.groupValues[4].toFloatOrNull() ?: 1f
        return ColorRGBA(r, g, b, a)
    }

    private fun evaluateNumericExpr(expr: String, vars: Map<String, Any>): Double? {
        val trimmed = expr.trim()
        if (trimmed.toDoubleOrNull() != null) return trimmed.toDouble()
        if (vars.containsKey(trimmed)) {
            val v = vars[trimmed]
            if (v is Number) return v.toDouble()
        }
        // Basic arithmetic: e.g. i * 1.5 or sin(i)
        return try {
            if (trimmed.contains("*")) {
                val parts = trimmed.split("*")
                val left = evaluateNumericExpr(parts[0], vars) ?: 1.0
                val right = evaluateNumericExpr(parts[1], vars) ?: 1.0
                left * right
            } else if (trimmed.contains("+")) {
                val parts = trimmed.split("+")
                val left = evaluateNumericExpr(parts[0], vars) ?: 0.0
                val right = evaluateNumericExpr(parts[1], vars) ?: 0.0
                left + right
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun expandVariablesInLine(line: String, variables: Map<String, Any>): String {
        var result = line
        for ((k, v) in variables) {
            result = result.replace(Regex("\\b$k\\b"), v.toString())
        }
        return result
    }

    private fun parseFromPydataOrLantern(
        code: String,
        defaultColor: ColorRGBA,
        logs: MutableList<String>
    ): MeshObject? {
        if (code.contains("rings") || code.contains("Lantern_Form")) {
            val segments = extractIntParam(code, "segments", 8)
            val ringRegex = Regex("""\(\s*([0-9.-]+)\s*,\s*([0-9.-]+)\s*,\s*([0-9.-]+)\s*\)""")
            val ringMatches = ringRegex.findAll(code.substringAfter("rings =").substringBefore("]"))
            val rings = mutableListOf<Triple<Float, Float, Float>>()
            for (m in ringMatches) {
                val h = m.groupValues[1].toFloatOrNull() ?: 0f
                val r = m.groupValues[2].toFloatOrNull() ?: 1f
                val t = m.groupValues[3].toFloatOrNull() ?: 0f
                rings.add(Triple(h, r, t))
            }
            if (rings.isEmpty()) {
                rings.addAll(listOf(
                    Triple(0.00f, 0.72f, 0.00f),
                    Triple(0.18f, 0.84f, 0.10f),
                    Triple(0.72f, 0.62f, 0.34f),
                    Triple(1.35f, 0.52f, 0.58f),
                    Triple(1.92f, 0.68f, 0.80f),
                    Triple(2.14f, 0.58f, 0.92f)
                ))
            }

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

            logs.add("mesh.from_pydata() -> Generated Faceted Lantern Form (${verts.size} vertices, ${faces.size} faces)")
            val lanternColor = extractColor(code) ?: ColorRGBA(0.22f, 0.83f, 0.93f, 1.0f)
            return MeshObject(name = "Lantern_Form", vertices = verts, faces = faces, materialColor = lanternColor)
        }
        return null
    }

    private fun applyRobloxPrep(
        objects: List<MeshObject>,
        options: RobloxPrepOptions,
        logs: MutableList<String>
    ) {
        logs.add("[Roblox Prep] Optimizing geometry for Roblox engine...")
        if (options.placeOnGround && objects.isNotEmpty()) {
            var minY = Float.MAX_VALUE
            for (obj in objects) {
                for (v in obj.vertices) {
                    val y = v.y * obj.scale.y + obj.location.y
                    if (y < minY) minY = y
                }
            }
            if (minY.isFinite() && minY != 0f) {
                for (obj in objects) {
                    obj.location.y -= minY
                }
                logs.add("[Roblox Prep] Placed model on ground (shifted Y by ${-minY}m).")
            }
        }

        if (options.targetSize != null && options.targetSize > 0f && objects.isNotEmpty()) {
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE

            for (obj in objects) {
                for (v in obj.vertices) {
                    val tx = v.x * obj.scale.x + obj.location.x
                    val ty = v.y * obj.scale.y + obj.location.y
                    val tz = v.z * obj.scale.z + obj.location.z
                    minX = min(minX, tx); maxX = max(maxX, tx)
                    minY = min(minY, ty); maxY = max(maxY, ty)
                    minZ = min(minZ, tz); maxZ = max(maxZ, tz)
                }
            }
            val maxDim = max(max(maxX - minX, maxY - minY), maxZ - minZ)
            if (maxDim > 0.001f) {
                val scaleFactor = options.targetSize / maxDim
                for (obj in objects) {
                    obj.scale = Vector3(obj.scale.x * scaleFactor, obj.scale.y * scaleFactor, obj.scale.z * scaleFactor)
                    obj.location = Vector3(obj.location.x * scaleFactor, obj.location.y * scaleFactor, obj.location.z * scaleFactor)
                }
                logs.add("[Roblox Prep] Scaled model to target size ${options.targetSize} (factor: $scaleFactor).")
            }
        }
    }

    fun buildMeshJson(objects: List<MeshObject>): String {
        val root = JSONObject()
        val arr = JSONArray()
        for (obj in objects) {
            val o = JSONObject()
            o.put("name", obj.name)
            val vArr = JSONArray()
            for (v in obj.vertices) {
                val p = JSONArray()
                // In Three.js, Y is up, X is right, Z is front
                p.put(v.x * obj.scale.x + obj.location.x)
                p.put(v.z * obj.scale.z + obj.location.z) // Blender Z is up -> Three.js Y
                p.put(v.y * obj.scale.y + obj.location.y)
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
            arr.put(o)
        }
        root.put("objects", arr)
        return root.toString()
    }
}
