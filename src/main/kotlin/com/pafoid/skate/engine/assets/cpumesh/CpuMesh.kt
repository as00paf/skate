package com.pafoid.skate.engine.assets.cpumesh

/**
 * A model's render mesh on the CPU (PHY-29 §6.4.1, AST-63): every part merged into one indexed triangle list in the
 * model's frame, as drawn (import scale and up axis applied). Vertices are welded where all their attributes match,
 * so a UV seam keeps two vertices at one position.
 */
class CpuMesh(
    /** x, y, z per vertex. */
    val positions: FloatArray,
    /** Unit normal per vertex (x, y, z). */
    val normals: FloatArray,
    /** u, v per vertex (first UV channel, flipped like the render path); zeros when the model has none. */
    val uvs: FloatArray,
    /** Three vertex indices per triangle. */
    val indices: IntArray,
    /** Material slot of each triangle: an index into [materials]. */
    val triangleMaterials: IntArray,
    /** Material names by slot, as in the model file. */
    val materials: List<String>,
) {
    init {
        require(positions.size % 3 == 0 && normals.size == positions.size && uvs.size == vertexCount * 2) { "vertex arrays disagree" }
        require(indices.size % 3 == 0 && triangleMaterials.size == triangleCount) { "triangle arrays disagree" }
    }

    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3

    /**
     * Closed surface: every edge, with vertices welded by position, is shared by exactly two triangles. Only such a
     * mesh has an inside, so only it can be cut and capped at runtime (§6.4.1). Computed once.
     */
    val watertight: Boolean by lazy { isWatertight(positions, indices) }

    /** Approximate memory held, for the cache budget. */
    val sizeBytes: Long get() = (positions.size + normals.size + uvs.size + indices.size + triangleMaterials.size) * 4L

    companion object {
        /** Positions closer than this (metres) count as one vertex for [watertight]. */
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
