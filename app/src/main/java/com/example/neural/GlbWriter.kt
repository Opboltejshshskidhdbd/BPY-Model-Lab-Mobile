package com.example.neural

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Writes a binary glTF (GLB) with positions, smooth normals, vertex colours and triangle indices. */
object GlbWriter {

    fun write(positions: FloatArray, indices: IntArray, colors: FloatArray): ByteArray {
        val vCount = positions.size / 3
        val normals = FloatArray(positions.size)
        var i = 0
        while (i + 2 < indices.size) {
            val a = indices[i] * 3
            val b = indices[i + 1] * 3
            val c = indices[i + 2] * 3
            val ux = positions[b] - positions[a]
            val uy = positions[b + 1] - positions[a + 1]
            val uz = positions[b + 2] - positions[a + 2]
            val vx = positions[c] - positions[a]
            val vy = positions[c + 1] - positions[a + 1]
            val vz = positions[c + 2] - positions[a + 2]
            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx
            for (k in intArrayOf(a, b, c)) {
                normals[k] += nx
                normals[k + 1] += ny
                normals[k + 2] += nz
            }
            i += 3
        }
        for (v in 0 until vCount) {
            val k = v * 3
            val len = sqrt(normals[k] * normals[k] + normals[k + 1] * normals[k + 1] + normals[k + 2] * normals[k + 2])
            if (len > 1e-12f) {
                normals[k] /= len
                normals[k + 1] /= len
                normals[k + 2] /= len
            } else {
                normals[k + 1] = 1f
            }
        }

        val min = FloatArray(3) { Float.MAX_VALUE }
        val max = FloatArray(3) { -Float.MAX_VALUE }
        for (v in 0 until vCount) for (axis in 0 until 3) {
            val value = positions[v * 3 + axis]
            if (value < min[axis]) min[axis] = value
            if (value > max[axis]) max[axis] = value
        }

        val posBytes = positions.size * 4
        val nrmBytes = normals.size * 4
        val colBytes = colors.size * 4
        val idxBytes = indices.size * 4
        fun pad(n: Int) = (4 - n % 4) % 4
        val offPos = 0
        val offNrm = offPos + posBytes + pad(posBytes)
        val offCol = offNrm + nrmBytes + pad(nrmBytes)
        val offIdx = offCol + colBytes + pad(colBytes)
        val binLen = offIdx + idxBytes + pad(idxBytes)

        val bin = ByteBuffer.allocate(binLen).order(ByteOrder.LITTLE_ENDIAN)
        bin.position(offPos); for (f in positions) bin.putFloat(f)
        bin.position(offNrm); for (f in normals) bin.putFloat(f)
        bin.position(offCol); for (f in colors) bin.putFloat(f)
        bin.position(offIdx); for (n in indices) bin.putInt(n)

        fun accessor(view: Int, component: Int, count: Int, type: String): JSONObject =
            JSONObject().put("bufferView", view).put("componentType", component).put("count", count).put("type", type)

        val doc = JSONObject()
            .put("asset", JSONObject().put("version", "2.0").put("generator", "bpy-model-lab-neural"))
            .put("scene", 0)
            .put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0))))
            .put("nodes", JSONArray().put(JSONObject().put("mesh", 0)))
            .put(
                "meshes", JSONArray().put(
                    JSONObject().put(
                        "primitives", JSONArray().put(
                            JSONObject()
                                .put("attributes", JSONObject().put("POSITION", 0).put("NORMAL", 1).put("COLOR_0", 2))
                                .put("indices", 3)
                                .put("material", 0)
                        )
                    )
                )
            )
            .put(
                "materials", JSONArray().put(
                    JSONObject().put(
                        "pbrMetallicRoughness",
                        JSONObject()
                            .put("baseColorFactor", JSONArray().put(1.0).put(1.0).put(1.0).put(1.0))
                            .put("metallicFactor", 0.0)
                            .put("roughnessFactor", 0.85)
                    )
                )
            )
            .put(
                "accessors", JSONArray()
                    .put(
                        accessor(0, 5126, vCount, "VEC3")
                            .put("min", JSONArray().put(min[0].toDouble()).put(min[1].toDouble()).put(min[2].toDouble()))
                            .put("max", JSONArray().put(max[0].toDouble()).put(max[1].toDouble()).put(max[2].toDouble()))
                    )
                    .put(accessor(1, 5126, vCount, "VEC3"))
                    .put(accessor(2, 5126, vCount, "VEC3"))
                    .put(accessor(3, 5125, indices.size, "SCALAR"))
            )
            .put(
                "bufferViews", JSONArray()
                    .put(JSONObject().put("buffer", 0).put("byteOffset", offPos).put("byteLength", posBytes).put("target", 34962))
                    .put(JSONObject().put("buffer", 0).put("byteOffset", offNrm).put("byteLength", nrmBytes).put("target", 34962))
                    .put(JSONObject().put("buffer", 0).put("byteOffset", offCol).put("byteLength", colBytes).put("target", 34962))
                    .put(JSONObject().put("buffer", 0).put("byteOffset", offIdx).put("byteLength", idxBytes).put("target", 34963))
            )
            .put("buffers", JSONArray().put(JSONObject().put("byteLength", binLen)))

        var json = doc.toString().toByteArray(Charsets.UTF_8)
        val jsonPad = pad(json.size)
        if (jsonPad > 0) json = json + ByteArray(jsonPad) { ' '.code.toByte() }

        val total = 12 + 8 + json.size + 8 + binLen
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67) // "glTF"
        out.putInt(2)
        out.putInt(total)
        out.putInt(json.size)
        out.putInt(0x4E4F534A) // "JSON"
        out.put(json)
        out.putInt(binLen)
        out.putInt(0x004E4942) // "BIN\0"
        out.put(bin.array())
        return out.array()
    }
}
