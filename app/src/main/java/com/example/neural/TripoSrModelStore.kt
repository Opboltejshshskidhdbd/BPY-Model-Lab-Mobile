package com.example.neural

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
 * Downloads the TripoSR ONNX graphs from Hugging Face on first use (they are far too big for the APK) and
 * remembers which files make up the model. File names are read from the repository listing instead of being
 * hard-coded, because the exporter's naming of the external-data file and of fp16 variants is not guaranteed.
 */
object TripoSrModelStore {
    private const val REPO = "brodatech/triposr-onnx"
    private const val MIN_FREE_EXTRA = 300L * 1024 * 1024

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

    class Installed(val triplane: File, val nerf: File, val config: File?)

    fun dir(context: Context): File = File(context.filesDir, "models/triposr").apply { mkdirs() }

    private fun marker(context: Context) = File(dir(context), "READY.txt")

    fun isReady(context: Context): Boolean = installed(context) != null

    fun installed(context: Context): Installed? {
        val m = marker(context)
        if (!m.exists()) return null
        val map = m.readLines().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i > 0) line.substring(0, i) to line.substring(i + 1) else null
        }.toMap()
        val tri = map["triplane"]?.let { File(dir(context), it) } ?: return null
        val nerf = map["nerf"]?.let { File(dir(context), it) } ?: return null
        if (!tri.exists() || !nerf.exists()) return null
        val cfg = map["config"]?.let { File(dir(context), it) }?.takeIf { it.exists() }
        return Installed(tri, nerf, cfg)
    }

    fun delete(context: Context) {
        dir(context).deleteRecursively()
    }

    suspend fun listRemote(): List<RemoteFile> = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://huggingface.co/api/models/$REPO/tree/main").build()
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

    fun choose(files: List<RemoteFile>, preferFp16: Boolean): ModelSet {
        fun isHalf(f: RemoteFile): Boolean {
            val n = f.path.lowercase()
            return "fp16" in n || "f16" in n || "half" in n
        }

        fun pick(logical: String): RemoteFile {
            val candidates = files.filter { it.path.endsWith(".onnx") && it.path.lowercase().contains(logical) }
            val half = candidates.filter { isHalf(it) }
            val full = candidates.filter { !isHalf(it) }
            return (if (preferFp16 && half.isNotEmpty()) half.first() else full.firstOrNull() ?: half.firstOrNull())
                ?: throw IOException("The repository has no $logical .onnx file")
        }

        val tri = pick("triplane")
        val nerf = pick("nerf")
        val extras = files.filter { f ->
            (f.path != tri.path && f.path.startsWith(tri.path)) ||
                (f.path != nerf.path && f.path.startsWith(nerf.path)) ||
                f.path.endsWith(".yaml") || f.path.endsWith(".yml")
        }
        return ModelSet(tri, nerf, extras)
    }

    /** Downloads (with resume) everything in the set. onProgress gets a short status line. */
    suspend fun download(context: Context, preferFp16: Boolean, onProgress: (String) -> Unit): ModelSet {
        val set = choose(listRemote(), preferFp16)
        val target = dir(context)
        val free = target.usableSpace
        val needMB = (set.totalBytes + MIN_FREE_EXTRA) / (1024 * 1024)
        val freeMB = free / (1024 * 1024)
        if (free < set.totalBytes + MIN_FREE_EXTRA) {
            throw IOException(
                "Not enough storage: need ~${needMB} MB, only ${freeMB} MB free"
            )
        }
        var doneBefore = 0L
        for (f in set.all) {
            downloadOne(f, target) { fileDone ->
                val done = doneBefore + fileDone
                onProgress("Downloading model %.0f / %.0f MB".format(done / 1e6, set.totalBytes / 1e6))
            }
            doneBefore += f.size
        }
        val config = set.extras.firstOrNull { it.path.endsWith(".yaml") || it.path.endsWith(".yml") }
        marker(context).writeText(
            "triplane=${set.triplane.name}\nnerf=${set.nerf.name}\n" + (if (config != null) "config=${config.name}\n" else "")
        )
        return set
    }

    private suspend fun downloadOne(f: RemoteFile, target: File, onBytes: (Long) -> Unit) = withContext(Dispatchers.IO) {
        val finalFile = File(target, f.name)
        if (finalFile.exists() && finalFile.length() == f.size) {
            onBytes(f.size)
            return@withContext
        }
        val part = File(target, f.name + ".part")
        val have = if (part.exists()) part.length() else 0L
        val builder = Request.Builder().url("https://huggingface.co/$REPO/resolve/main/${f.path}")
        if (have > 0) builder.header("Range", "bytes=$have-")
        client.newCall(builder.build()).execute().use { response ->
            if (response.code == 416 && have == f.size) {
                // already complete
            } else {
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} while downloading ${f.name}")
                val append = response.code == 206 && have > 0
                var written = if (append) have else 0L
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
        if (part.length() != f.size) throw IOException("${f.name} is incomplete (${part.length()} of ${f.size} bytes); try again to resume")
        if (finalFile.exists()) finalFile.delete()
        if (!part.renameTo(finalFile)) throw IOException("Could not finish ${f.name}")
        onBytes(f.size)
    }
}
