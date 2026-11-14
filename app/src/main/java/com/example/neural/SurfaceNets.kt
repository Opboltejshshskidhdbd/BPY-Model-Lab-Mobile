package com.example.neural

class MeshData(val vertices: FloatArray, val indices: IntArray)

/**
 * Naive surface nets: turns a density grid into a smooth triangle mesh without lookup tables.
 * Grid index = (x * n + y) * n + z, "inside" means density > iso. Vertices come back in voxel coordinates.
 * (The same algorithm was checked in Python: watertight and outward-facing on a sphere.)
 */
object SurfaceNets {
    private val CORNERS = arrayOf(
        intArrayOf(0, 0, 0), intArrayOf(1, 0, 0), intArrayOf(0, 1, 0), intArrayOf(1, 1, 0),
        intArrayOf(0, 0, 1), intArrayOf(1, 0, 1), intArrayOf(0, 1, 1), intArrayOf(1, 1, 1)
    )
    private val EDGES = arrayOf(
        intArrayOf(0, 1), intArrayOf(2, 3), intArrayOf(4, 5), intArrayOf(6, 7),
        intArrayOf(0, 2), intArrayOf(1, 3), intArrayOf(4, 6), intArrayOf(5, 7),
        intArrayOf(0, 4), intArrayOf(1, 5), intArrayOf(2, 6), intArrayOf(3, 7)
    )

    private class FloatBuf {
        var a = FloatArray(3 * 8192)
        var n = 0
        fun add3(x: Float, y: Float, z: Float) {
            if (n + 3 > a.size) a = a.copyOf(a.size * 2)
            a[n++] = x; a[n++] = y; a[n++] = z
        }
    }

    private class IntBuf {
        var a = IntArray(6 * 8192)
        var n = 0
        fun add(v: Int) {
            if (n + 1 > a.size) a = a.copyOf(a.size * 2)
            a[n++] = v
        }
    }

    fun build(d: FloatArray, n: Int, iso: Float): MeshData {
        val m = n - 1
        val cell = IntArray(m * m * m) { -1 }
        val verts = FloatBuf()
        var vertexCount = 0
        val vals = FloatArray(8)

        for (x in 0 until m) for (y in 0 until m) for (z in 0 until m) {
            var mask = 0
            for (c in 0 until 8) {
                val co = CORNERS[c]
                val v = d[((x + co[0]) * n + (y + co[1])) * n + (z + co[2])]
                vals[c] = v
                if (v > iso) mask = mask or (1 shl c)
            }
            if (mask == 0 || mask == 255) continue
            var ax = 0f
            var ay = 0f
            var az = 0f
            var cnt = 0
            for (e in EDGES) {
                val a = e[0]
                val b = e[1]
                if (((mask shr a) and 1) != ((mask shr b) and 1)) {
                    val t = (iso - vals[a]) / (vals[b] - vals[a])
                    val pa = CORNERS[a]
                    val pb = CORNERS[b]
                    ax += pa[0] + (pb[0] - pa[0]) * t
                    ay += pa[1] + (pb[1] - pa[1]) * t
                    az += pa[2] + (pb[2] - pa[2]) * t
                    cnt++
                }
            }
            verts.add3(x + ax / cnt, y + ay / cnt, z + az / cnt)
            cell[(x * m + y) * m + z] = vertexCount
            vertexCount++
        }

        val tris = IntBuf()
        fun cellAt(x: Int, y: Int, z: Int): Int =
            if (x < 0 || y < 0 || z < 0 || x >= m || y >= m || z >= m) -1 else cell[(x * m + y) * m + z]

        fun quad(c0: Int, c1: Int, c2: Int, c3: Int, flip: Boolean) {
            if (c0 < 0 || c1 < 0 || c2 < 0 || c3 < 0) return
            val b = if (flip) c3 else c1
            val d3 = if (flip) c1 else c3
            tris.add(c0); tris.add(b); tris.add(c2)
            tris.add(c0); tris.add(c2); tris.add(d3)
        }

        fun inside(x: Int, y: Int, z: Int): Boolean = d[(x * n + y) * n + z] > iso

        for (x in 0 until n) for (y in 0 until n) for (z in 0 until n) {
            val here = inside(x, y, z)
            if (x < n - 1 && here != inside(x + 1, y, z)) {
                quad(cellAt(x, y - 1, z - 1), cellAt(x, y, z - 1), cellAt(x, y, z), cellAt(x, y - 1, z), !here)
            }
            if (y < n - 1 && here != inside(x, y + 1, z)) {
                quad(cellAt(x - 1, y, z - 1), cellAt(x - 1, y, z), cellAt(x, y, z), cellAt(x, y, z - 1), !here)
            }
            if (z < n - 1 && here != inside(x, y, z + 1)) {
                quad(cellAt(x - 1, y - 1, z), cellAt(x, y - 1, z), cellAt(x, y, z), cellAt(x - 1, y, z), !here)
            }
        }
        return MeshData(verts.a.copyOf(verts.n), tris.a.copyOf(tris.n))
    }
}
