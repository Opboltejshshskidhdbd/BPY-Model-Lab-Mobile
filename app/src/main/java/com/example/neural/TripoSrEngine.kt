package com.example.neural

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

/**
 * On-device single-image -> 3D with the TripoSR ONNX graphs (ONNX Runtime, CPU).
 * Stage 1: image encoder + triplane transformer (heavy, run once, session closed afterwards to free RAM).
 * Stage 2: the NeRF decoder is queried on a density grid, the grid is meshed with surface nets, vertex colours
 * come from a second query. The result is written as a GLB the in-app viewer can show.
 *
 * Unverified assumptions (check against the first real run): graph input/output names are found by name with an
 * index fallback; density threshold 25 and radius 0.87 follow the upstream TripoSR defaults; orientation uses the
 * mapping of the upstream Gradio demo.
 */
class TripoSrEngine(private val context: Context) {

    enum class Quality(val resolution: Int, val label: String) {
        FAST(96, "Fast"), BALANCED(128, "Balanced"), HIGH(192, "High"), MAX(256, "Max (needs lots of RAM)")
    }

    class Result(
        val glb: ByteArray,
        val vertices: Int,
        val triangles: Int,
        val log: List<String>,
        val triplaneMs: Long,
        val gridMs: Long,
        val totalMs: Long
    )

    private val imageSize = 512

    suspend fun generate(
        bitmap: Bitmap,
        installed: TripoSrModelStore.Installed,
        quality: Quality,
        threshold: Float = 25f,
        onProgress: (String) -> Unit
    ): Result = withContext(Dispatchers.Default) {
        val log = ArrayList<String>()
        fun say(line: String) {
            log.add(line)
            onProgress(line)
        }

        val t0 = System.currentTimeMillis()
        val radius = readRadius(installed.config)
        val env = OrtEnvironment.getEnvironment()

        say("Preparing the image")
        val image = prepareImage(bitmap, log)

        // ---- stage 1: triplane
        val tTri = System.currentTimeMillis()
        say("Loading the image-to-triplane model (large, please wait)")
        val (triShape, triData) = createOptions().use { opts ->
            env.createSession(installed.triplane.absolutePath, opts).use { session ->
                directTensor(env, image, longArrayOf(1, 3, imageSize.toLong(), imageSize.toLong())).use { input ->
                    say("Running the transformer (this is the slow step)")
                    session.run(mapOf(session.inputNames.first() to input)).use { out ->
                        val t = out.get(0) as OnnxTensor
                        val shape = t.info.shape
                        val buf = t.floatBuffer
                        val data = FloatArray(buf.remaining())
                        buf.get(data)
                        Pair(shape, data)
                    }
                }
            }
        }
        System.gc()
        coroutineContext.ensureActive()
        val triplaneMs = System.currentTimeMillis() - tTri
        say("Triplane ready in ${triplaneMs / 1000}s (shape ${triShape.joinToString("x")})")
        val tGrid = System.currentTimeMillis()

        // ---- stage 2: nerf decoder
        val n = quality.resolution
        val chunk = 65536
        createOptions().use { opts ->
            env.createSession(installed.nerf.absolutePath, opts).use { nerf ->
                val inNames = nerf.inputNames.toList()
                val triName = inNames.firstOrNull { it.contains("tri", ignoreCase = true) } ?: inNames[0]
                val xyzName = inNames.firstOrNull { it != triName } ?: throw IllegalStateException("The NeRF graph needs two inputs")
                directTensor(env, triData, triShape).use { triTensor ->

                    fun query(points: FloatArray, k: Int): Pair<FloatArray, FloatArray> {
                        return directTensor(env, points, longArrayOf(k.toLong(), 3), k * 3).use { xyz ->
                            nerf.run(mapOf(triName to triTensor, xyzName to xyz)).use { out ->
                                val outNames = nerf.outputNames.toList()
                                val di = outNames.indexOfFirst { it.contains("dens", ignoreCase = true) }.let { if (it < 0) 0 else it }
                                val ci = outNames.indexOfFirst { it.contains("col", ignoreCase = true) }.let { if (it < 0) 1 else it }
                                val dBuf = (out.get(di) as OnnxTensor).floatBuffer
                                val cBuf = (out.get(ci) as OnnxTensor).floatBuffer
                                val d = FloatArray(dBuf.remaining())
                                dBuf.get(d)
                                val c = FloatArray(cBuf.remaining())
                                cBuf.get(c)
                                Pair(d, c)
                            }
                        }
                    }

                    val total = n * n * n
                    val density = FloatArray(total)
                    val pts = FloatArray(chunk * 3)
                    var start = 0
                    var lastPercent = -1
                    say("Sampling a ${n}^3 density grid")
                    while (start < total) {
                        coroutineContext.ensureActive()
                        val k = min(chunk, total - start)
                        for (j in 0 until k) {
                            val f = start + j
                            val x = f / (n * n)
                            val y = (f / n) % n
                            val z = f % n
                            pts[j * 3] = (x.toFloat() / (n - 1) * 2f - 1f) * radius
                            pts[j * 3 + 1] = (y.toFloat() / (n - 1) * 2f - 1f) * radius
                            pts[j * 3 + 2] = (z.toFloat() / (n - 1) * 2f - 1f) * radius
                        }
                        val (d, _) = query(pts, k)
                        if (d.size < k) throw IllegalStateException("Unexpected density output size ${d.size} for $k points")
                        System.arraycopy(d, 0, density, start, k)
                        start += k
                        val percent = start * 100 / total
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress("Sampling density grid: $percent%")
                        }
                    }

                    var dMin = Float.MAX_VALUE
                    var dMax = -Float.MAX_VALUE
                    var above = 0
                    for (v in density) {
                        if (v < dMin) dMin = v
                        if (v > dMax) dMax = v
                        if (v > threshold) above++
                    }
                    log.add("density min %.2f max %.2f, %.1f%% of the grid above threshold %.1f".format(dMin, dMax, above * 100.0 / total, threshold))

                    say("Building the mesh")
                    var iso = threshold
                    var mesh = SurfaceNets.build(density, n, iso)
                    if (mesh.vertices.isEmpty() && dMax > 0f) {
                        iso = dMax * 0.3f
                        say("No surface at that threshold; retrying with %.2f".format(iso))
                        mesh = SurfaceNets.build(density, n, iso)
                    }
                    if (mesh.vertices.isEmpty()) throw IllegalStateException("The model found no object in the image (density max %.2f)".format(dMax))
                    val vCount = mesh.vertices.size / 3

                    // world positions of the vertices (grid -> [-radius, radius])
                    val world = FloatArray(mesh.vertices.size)
                    for (i in world.indices) world[i] = (mesh.vertices[i] / (n - 1) * 2f - 1f) * radius

                    // vertex colours
                    val colors = FloatArray(vCount * 3)
                    var cs = 0
                    say("Colouring $vCount vertices")
                    while (cs < vCount) {
                        coroutineContext.ensureActive()
                        val k = min(chunk, vCount - cs)
                        System.arraycopy(world, cs * 3, pts, 0, k * 3)
                        val (_, c) = query(pts, k)
                        val stride = if (k > 0) c.size / k else 0
                        if (stride >= 3) {
                            // the colour output may carry more than 3 channels per point: use the first three
                            for (j in 0 until k) for (ch in 0 until 3) colors[(cs + j) * 3 + ch] = c[j * stride + ch].coerceIn(0f, 1f)
                        } else {
                            for (j in 0 until k * 3) colors[cs * 3 + j] = 0.7f
                        }
                        cs += k
                    }

                    // orientation (upstream Gradio demo: Rx(-90) then Ry(+90)), then centre on X/Z, stand on Y=0, 1 unit tall
                    val oriented = FloatArray(vCount * 3)
                    for (i in 0 until vCount) {
                        val x = world[i * 3]
                        val y = world[i * 3 + 1]
                        val z = world[i * 3 + 2]
                        oriented[i * 3] = -y
                        oriented[i * 3 + 1] = z
                        oriented[i * 3 + 2] = -x
                    }
                    normalizePlacement(oriented, 1.0f)

                    say("Writing the GLB")
                    val glb = GlbWriter.write(oriented, mesh.indices, colors)
                    val now = System.currentTimeMillis()
                    log.add("mesh: $vCount vertices, ${mesh.indices.size / 3} triangles, GLB ${glb.size / 1024} KB")
                    log.add("timing: triplane ${triplaneMs / 1000}s, density grid + mesh ${(now - tGrid) / 1000}s, total ${(now - t0) / 1000}s")
                    Result(glb, vCount, mesh.indices.size / 3, log, triplaneMs, now - tGrid, now - t0)
                }
            }
        }
    }

    private fun createOptions(): OrtSession.SessionOptions {
        val opts = OrtSession.SessionOptions()
        opts.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 6))
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
        try {
            opts.setCPUArenaAllocator(false)
            opts.setMemoryPatternOptimization(false)
        } catch (_: Throwable) {
        }
        return opts
    }

    private fun directTensor(env: OrtEnvironment, data: FloatArray, shape: LongArray, count: Int = data.size): OnnxTensor {
        val bb = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
        val fb: FloatBuffer = bb.asFloatBuffer()
        fb.put(data, 0, count)
        fb.rewind()
        return OnnxTensor.createTensor(env, fb, shape)
    }

    private fun readRadius(config: java.io.File?): Float {
        if (config == null) return 0.87f
        return try {
            config.readLines().firstNotNullOfOrNull { line ->
                val t = line.trim()
                if (t.startsWith("radius:")) t.removePrefix("radius:").trim().toFloatOrNull() else null
            } ?: 0.87f
        } catch (_: Exception) {
            0.87f
        }
    }

    /** CHW float image 512x512: subject (alpha if present) scaled to 85% and composited on mid-grey, as TripoSR expects. */
    private fun prepareImage(source: Bitmap, log: MutableList<String>): FloatArray {
        val bmp = source.copy(Bitmap.Config.ARGB_8888, false)
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        var transparent = 0
        for (y in 0 until h) for (x in 0 until w) {
            val a = Color.alpha(px[y * w + x])
            if (a < 250) transparent++
            if (a > 16) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) {
            minX = 0; minY = 0; maxX = w - 1; maxY = h - 1
        }
        if (transparent < w * h / 50) {
            log.add("Note: the image has no transparent background; results are best with a cut-out subject (automatic background removal comes later)")
        }
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        val scale = imageSize * 0.85f / max(bw, bh)
        val canvasBmp = Bitmap.createBitmap(imageSize, imageSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBmp)
        canvas.drawColor(Color.rgb(128, 128, 128))
        val m = Matrix()
        m.postTranslate(-(minX + bw / 2f), -(minY + bh / 2f))
        m.postScale(scale, scale)
        m.postTranslate(imageSize / 2f, imageSize / 2f)
        canvas.drawBitmap(bmp, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        val out = IntArray(imageSize * imageSize)
        canvasBmp.getPixels(out, 0, imageSize, 0, 0, imageSize, imageSize)
        val chw = FloatArray(3 * imageSize * imageSize)
        val plane = imageSize * imageSize
        for (i in 0 until plane) {
            chw[i] = Color.red(out[i]) / 255f
            chw[plane + i] = Color.green(out[i]) / 255f
            chw[2 * plane + i] = Color.blue(out[i]) / 255f
        }
        return chw
    }

    private fun normalizePlacement(v: FloatArray, targetHeight: Float) {
        val count = v.size / 3
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        for (i in 0 until count) {
            val x = v[i * 3]; val y = v[i * 3 + 1]; val z = v[i * 3 + 2]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
        }
        val height = max(maxY - minY, 1e-6f)
        val s = targetHeight / height
        val cx = (minX + maxX) / 2f
        val cz = (minZ + maxZ) / 2f
        for (i in 0 until count) {
            v[i * 3] = (v[i * 3] - cx) * s
            v[i * 3 + 1] = (v[i * 3 + 1] - minY) * s
            v[i * 3 + 2] = (v[i * 3 + 2] - cz) * s
        }
    }
}
