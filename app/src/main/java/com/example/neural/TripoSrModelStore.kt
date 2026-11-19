package com.example.neural

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * TripoSR ONNX model variants: several can be installed side by side, each in its own folder, and the user picks
 * which one to download (see NeuralModelPanel). File names are read from the repository listing instead of being
 * hard-coded, because the exporter's naming of the external-data file is not guaranteed.
 */
object TripoSrModelStore {

    class Variant(
        val id: String,
        val title: String,
        val repo: String,
        val approxBytes: Long,
        val note: String
    )

    val VARIANTS: List<Variant> = listOf(
        Variant(
            "compact", "TripoSR compact", "Heliosoph/triposr-onnx", 1_700_000_000L,
            "About 1.6 GB of weights (per its README), MIT licence stated in the repository. Start with this one."
        ),
        Variant(
            "large", "TripoSR large export", "brodatech/triposr-onnx", 3_400_000_000L,
            "The same model exported bigger (about 3.4 GB measured). Only use it if the compact one does not work."
        )
    )

    private const val MIN_FREE_EXTRA = 300L * 1024 * 1024

    private val downloadLock = Mutex()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    class RemoteFile(val path: String, val size: Long) {
        val name: String get() = path.substringAfterLast('/')
    }

    class ModelSet(val triplane: RemoteFile, val nerf: RemoteFile, val extras: List<RemoteFile>) {
        val all: List<RemoteFile> get() = listOf(triplane, nerf) + extras
        val totalBytes: Long get() = all.sumOf { it.size }
    }

    class Installed(val variantId: String, val triplane: File, val nerf: File, val config: File?)

    private fun prefs(context: Context) = context.getSharedPreferences("neural_models", Context.MODE_PRIVATE)

    private fun root(context: Context): File = File(context.filesDir, "models/triposr").apply { mkdirs() }

    fun variantDir(context: Context, v: Variant): File = File(root(context), v.id).apply { mkdirs() }

    private fun marker(context: Context, v: Variant) = File(variantDir(context, v), "READY.txt")

    /** Earlier builds saved the files straight into models/triposr (that was the large export): move them over. */
    private fun migrateLegacy(context: Context) {
        val legacy = root(context)
        val loose = legacy.listFiles { f -> f.isFile } ?: return
        if (loose.isEmpty()) return
        val large = VARIANTS.first { it.id == "large" }
        val target = variantDir(context, large)
        for (f in loose) {
            val dest = File(target, f.name)
            if (!dest.exists()) f.renameTo(dest) else f.delete()
        }
    }

    fun installed(context: Context, v: Variant): Installed? {
        migrateLegacy(context)
        val m = marker(context, v)
        if (!m.exists()) return null
        val map = m.readLines().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i > 0) line.substring(0, i) to line.substring(i + 1) else null
        }.toMap()
        val dir = variantDir(context, v)
        val tri = map["triplane"]?.let { File(dir, it) } ?: return null
        val nerf = map["nerf"]?.let { File(dir, it) } ?: return null
        if (!tri.exists() || !nerf.exists()) return null
        val cfg = map["config"]?.let { File(dir, it) }?.takeIf { it.exists() }
        return Installed(v.id, tri, nerf, cfg)
    }

    fun isInstalled(context: Context, v: Variant): Boolean = installed(context, v) != null

    fun anyInstalled(context: Context): Boolean = VARIANTS.any { isInstalled(context, it) }

    /** The variant used for generation: the one the user picked, else the first installed one. */
    fun active(context: Context): Installed? {
        val picked = prefs(context).getString("active", null)
        val order = VARIANTS.sortedBy { if (it.id == picked) 0 else 1 }
        for (v in order) installed(context, v)?.let { return it }
        return null
    }

    fun setActive(context: Context, v: Variant) {
        prefs(context).edit().putString("active", v.id).apply()
    }

    fun activeId(context: Context): String? = active(context)?.variantId

    fun delete(context: Context, v: Variant) {
        variantDir(context, v).deleteRecursively()
    }

    suspend fun listRemote(repo: String): List<RemoteFile> = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://huggingface.co/api/models/$repo/tree/main").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} while listing the model files")
            val arr = JSONArray(response.body?.string().orEmpty())
            val out = ArrayList<RemoteFile>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("type") == "file") {
                    val size = if (o.has("lfs")) o.getJSONObject("lfs").optLong("size", o.optLong("size")) else o.optLong("size")
                    out.add(RemoteFile(o.getString("path"), size))
                }
            }
            out
        }
    }

    fun choose(files: List<RemoteFile>): ModelSet {
        fun pick(logical: String): RemoteFile =
            files.firstOrNull { it.path.endsWith(".onnx") && it.path.lowercase().contains(logical) }
                ?: throw IOException("The repository has no $logical .onnx file")

        val tri = pick("triplane")
        val nerf = pick("nerf")
        val extras = files.filter { f ->
            (f.path != tri.path && f.path.startsWith(tri.path)) ||
                (f.path != nerf.path && f.path.startsWith(nerf.path)) ||
                f.path.endsWith(".yaml") || f.path.endsWith(".yml")
        }
        return ModelSet(tri, nerf, extras)
    }

    /** Downloads (with resume) one variant. Only one download can run at a time. */
    suspend fun download(context: Context, v: Variant, onProgress: (String) -> Unit) {
        if (!downloadLock.tryLock()) throw IOException("Another model download is already running")
        try {
            val set = choose(listRemote(v.repo))
            val target = variantDir(context, v)
            val need = set.totalBytes - target.listFiles().orEmpty().sumOf { it.length() }
            val free = target.usableSpace
            if (free < need + MIN_FREE_EXTRA) {
                throw IOException(
                    "Not enough storage: need about ${need / 1_000_000} MB more, only ${free / 1_000_000} MB free"
                )
            }
            var doneBefore = 0L
            for (f in set.all) {
                downloadOne(v.repo, f, target) { fileDone ->
                    val done = doneBefore + fileDone
                    onProgress("Downloading ${v.title}: ${done / 1_000_000} / ${set.totalBytes / 1_000_000} MB")
                }
                doneBefore += f.size
            }
            val config = set.extras.firstOrNull { it.path.endsWith(".yaml") || it.path.endsWith(".yml") }
            marker(context, v).writeText(
                "triplane=${set.triplane.name}\nnerf=${set.nerf.name}\n" + (if (config != null) "config=${config.name}\n" else "")
            )
        } finally {
            downloadLock.unlock()
        }
    }

    private suspend fun downloadOne(repo: String, f: RemoteFile, target: File, onBytes: (Long) -> Unit) =
        withContext(Dispatchers.IO) {
            val finalFile = File(target, f.name)
            if (finalFile.exists() && f.size > 0 && finalFile.length() == f.size) {
                onBytes(f.size)
                return@withContext
            }
            val part = File(target, f.name + ".part")
            var restarts = 0
            while (true) {
                var have = if (part.exists()) part.length() else 0L
                // a partial file bigger than the real file is corrupt: start again
                if (f.size > 0 && have > f.size) {
                    part.delete()
                    have = 0L
                }
                val builder = Request.Builder().url("https://huggingface.co/$repo/resolve/main/${f.path}")
                if (have > 0) builder.header("Range", "bytes=$have-")
                var serverTotal = -1L
                var needRestart = false
                client.newCall(builder.build()).execute().use { response ->
                    if (response.code == 416) {
                        // "range not satisfiable": the partial file is either already complete or garbage
                        val total = response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                        if (total != null && total == have) {
                            serverTotal = total
                        } else {
                            part.delete()
                            needRestart = true
                        }
                    } else {
                        if (!response.isSuccessful) throw IOException("HTTP ${response.code} while downloading ${f.name}")
                        val append = response.code == 206 && have > 0
                        var written = if (append) have else 0L
                        serverTotal = if (response.code == 206) {
                            response.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1L
                        } else {
                            response.body?.contentLength() ?: -1L
                        }
                        val body = response.body ?: throw IOException("Empty response for ${f.name}")
                        FileOutputStream(part, append).use { out ->
                            body.byteStream().use { input ->
                                val buf = ByteArray(256 * 1024)
                                var lastReport = 0L
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    written += n
                                    if (written - lastReport > 8L * 1024 * 1024) {
                                        lastReport = written
                                        onBytes(written)
                                    }
                                }
                            }
                        }
                    }
                }
                if (needRestart) {
                    restarts++
                    if (restarts > 2) throw IOException("The server keeps refusing to resume ${f.name}; delete the model and download it again")
                    continue
                }
                // trust the size the server reports over the listing
                val expected = if (serverTotal > 0) serverTotal else f.size
                if (expected > 0 && part.length() != expected) {
                    throw IOException("${f.name} is incomplete (${part.length()} of $expected bytes); tap download again to resume")
                }
                break
            }
            if (finalFile.exists()) finalFile.delete()
            if (!part.renameTo(finalFile)) throw IOException("Could not finish ${f.name}")
            onBytes(finalFile.length())
        }
}
