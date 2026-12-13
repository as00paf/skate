package com.pafoid.skate.engine.assets.cpumesh

/**
 * A model's render mesh on the CPU, merged into one indexed triangle list as drawn (import scale and up axis applied).
 * Vertices are welded where all attributes match, so a UV seam keeps two vertices at one position.
 */
class CpuMesh(
    val positions: FloatArray,
    val normals: FloatArray,
    /** First UV channel, flipped like the render path; zeros when the model has none. */
    val uvs: FloatArray,
    val indices: IntArray,
    /** An index into [materials] per triangle. */
    val triangleMaterials: IntArray,
    val materials: List<String>,
) {
    init {
        require(positions.size % 3 == 0 && normals.size == positions.size && uvs.size == vertexCount * 2) { "vertex arrays disagree" }
        require(indices.size % 3 == 0 && triangleMaterials.size == triangleCount) { "triangle arrays disagree" }
    }

    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3

    /** Every edge, with vertices welded by position, is shared by exactly two triangles: only then can it be cut and capped. */
    val watertight: Boolean by lazy { isWatertight(positions, indices) }

    val sizeBytes: Long get() = (positions.size + normals.size + uvs.size + indices.size + triangleMaterials.size) * 4L

    companion object {
        /** Metres. */
        const val WELD_EPSILON = 1e-5f

        fun isWatertight(positions: FloatArray, indices: IntArray): Boolean {
            if (indices.isEmpty()) return false
            val welded = IntArray(positions.size / 3)
            val ids = HashMap<Triple<Long, Long, Long>, Int>()
            for (v in welded.indices) {
                val key = Triple(cell(positions[v * 3]), cell(positions[v * 3 + 1]), cell(positions[v * 3 + 2]))
                welded[v] = ids.getOrPut(key) { ids.size }
            }
            val edges = HashMap<Long, Int>()
            var faces = 0
            for (t in 0 until indices.size / 3) {
                val a = welded[indices[t * 3]]; val b = welded[indices[t * 3 + 1]]; val c = welded[indices[t * 3 + 2]]
                if (a == b || b == c || a == c) continue // degenerate: no area, no edges of its own
                faces++
                for ((p, q) in arrayOf(a to b, b to c, c to a)) edges.merge(edge(p, q), 1, Int::plus)
            }
            return faces > 0 && edges.values.all { it == 2 }
        }

        private fun cell(x: Float): Long = Math.round(x / WELD_EPSILON.toDouble())

        private fun edge(p: Int, q: Int): Long = if (p < q) (p.toLong() shl 32) or q.toLong() else (q.toLong() shl 32) or p.toLong()
    }
}
