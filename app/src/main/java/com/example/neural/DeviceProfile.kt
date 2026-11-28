package com.example.neural

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.nio.ByteBuffer

/**
 * What this phone can probably handle. The RAM thresholds are estimates (not measured on many devices): the
 * ONNX Runtime loads the full weights into memory, so the heavy step needs several times the model size.
 */
object DeviceProfile {

    class Info(
        val deviceName: String,
        val totalRamMb: Long,
        val availRamMb: Long,
        val freeStorageMb: Long,
        val cores: Int,
        val abi: String,
        val sdk: Int
    )

    enum class Fit(val label: String) {
        GOOD("Good: should run well"),
        OK("Possible: use Fast or Balanced quality"),
        RISKY("Risky: may run out of memory"),
        NO("Won't run on this device")
    }

    class Assessment(val fit: Fit, val reason: String)

    class BenchResult(val gflops: Double, val memoryProbeMb: Long, val seconds: Double)

    fun read(context: Context): Info {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val stat = StatFs(context.filesDir.absolutePath)
        return Info(
            deviceName = (Build.MANUFACTURER + " " + Build.MODEL).trim(),
            totalRamMb = mi.totalMem / (1024 * 1024),
            availRamMb = mi.availMem / (1024 * 1024),
            freeStorageMb = stat.availableBytes / (1024 * 1024),
            cores = Runtime.getRuntime().availableProcessors(),
            abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
            sdk = Build.VERSION.SDK_INT
        )
    }

    fun assess(info: Info, v: TripoSrModelStore.Variant): Assessment {
        val needStorageMb = v.approxBytes / (1024 * 1024) + 500
        if (!info.abi.contains("arm64")) return Assessment(Fit.NO, "Needs a 64-bit ARM phone (this one reports ${info.abi})")
        if (info.freeStorageMb < needStorageMb) {
            return Assessment(Fit.NO, "Needs about $needStorageMb MB free storage, you have ${info.freeStorageMb} MB")
        }
        // The fp32 ONNX bundle needs roughly 3.35 GB of weights, and the decoder queries
        // a dense grid on top of that. These thresholds are for that one model.
        val good = 10_000L
        val ok = 7_000L
        val ram = info.totalRamMb
        return when {
            ram >= good -> Assessment(Fit.GOOD, "$ram MB RAM is plenty for this model")
            ram >= ok -> Assessment(Fit.OK, "$ram MB RAM: it should load, but keep other apps closed")
            ram >= (ok * 0.85).toLong() -> Assessment(Fit.RISKY, "$ram MB RAM is borderline for this model")
            else -> Assessment(Fit.NO, "$ram MB RAM is too little for this model")
        }
    }

    /** The variant that fits best, or null when none fits. */
    fun best(info: Info): TripoSrModelStore.Variant? {
        val rank = TripoSrModelStore.VARIANTS.map { it to assess(info, it).fit }
        return rank.filter { it.second != Fit.NO }
            .minByOrNull { (v, fit) -> fit.ordinal * 10 + (if (v.approxBytes < 2_000_000_000L) 0 else 1) }
            ?.first
    }

    fun recommendedQuality(info: Info): TripoSrEngine.Quality = when {
        info.totalRamMb >= 14_000 -> TripoSrEngine.Quality.MAX
        info.totalRamMb >= 11_000 -> TripoSrEngine.Quality.HIGH
        info.totalRamMb >= 7_000 -> TripoSrEngine.Quality.BALANCED
        else -> TripoSrEngine.Quality.FAST
    }

    /** Short CPU test plus a probe of how much native memory the app can grab right now. */
    fun benchmark(context: Context): BenchResult {
        val started = System.nanoTime()
        val n = 128
        val a = FloatArray(n * n) { (it % 7) * 0.1f }
        val b = FloatArray(n * n) { (it % 5) * 0.2f }
        val c = FloatArray(n * n)
        var loops = 0
        val limit = System.nanoTime() + 700_000_000L
        while (System.nanoTime() < limit) {
            for (i in 0 until n) for (k in 0 until n) {
                val aik = a[i * n + k]
                for (j in 0 until n) c[i * n + j] += aik * b[k * n + j]
            }
            loops++
        }
        val cpuSeconds = (System.nanoTime() - started) / 1e9
        val gflops = 2.0 * n * n * n * loops / cpuSeconds / 1e9

        val info = read(context)
        val cap = (info.availRamMb * 6 / 10).coerceAtMost(3000L)
        val blocks = ArrayList<ByteBuffer>()
        var probed = 0L
        try {
            while (probed + 64 <= cap) {
                val bb = ByteBuffer.allocateDirect(64 * 1024 * 1024)
                var p = 0
                while (p < bb.capacity()) {
                    bb.put(p, 1)
                    p += 4096
                }
                blocks.add(bb)
                probed += 64
            }
        } catch (_: Throwable) {
        }
        blocks.clear()
        System.gc()
        return BenchResult(gflops, probed, (System.nanoTime() - started) / 1e9)
    }
}
