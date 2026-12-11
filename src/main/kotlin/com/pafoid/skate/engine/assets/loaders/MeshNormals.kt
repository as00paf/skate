package com.pafoid.skate.engine.assets.loaders

import kotlin.math.sqrt

/** `aiProcess_GenSmoothNormals` only fills meshes with no normals at all, so all-zero normals (`vn 0 0 0`) need replacing. */
object MeshNormals {
    private const val EPSILON_SQ = 1e-12f

    fun needsRegeneration(normals: FloatArray): Boolean {
        for (i in 0 until normals.size / 3) {
            val x = normals[i * 3]
            val y = normals[i * 3 + 1]
            val z = normals[i * 3 + 2]
            if (x * x + y * y + z * z > EPSILON_SQ) return false
        }
        return true
    }

    /** Area-weighted; vertices at one position (UV seams) share a normal so seams do not show. A vertex with no area gets (0, 1, 0). */
    fun smooth(positions: FloatArray, indices: IntArray): FloatArray {
        val vertexCount = positions.size / 3
        val groupOf = IntArray(vertexCount)
        val groups = HashMap<Triple<Float, Float, Float>, Int>()
        for (v in 0 until vertexCount) {
            // + 0f turns -0.0 into 0.0: Float keys compare them as different values.
            val key = Triple(positions[v * 3] + 0f, positions[v * 3 + 1] + 0f, positions[v * 3 + 2] + 0f)
            groupOf[v] = groups.getOrPut(key) { groups.size }
        }

        val sums = FloatArray(groups.size * 3)
        for (t in 0 until indices.size / 3) {
            val a = indices[t * 3]
            val b = indices[t * 3 + 1]
            val c = indices[t * 3 + 2]
            val e1x = positions[b * 3] - positions[a * 3]
            val e1y = positions[b * 3 + 1] - positions[a * 3 + 1]
            val e1z = positions[b * 3 + 2] - positions[a * 3 + 2]
            val e2x = positions[c * 3] - positions[a * 3]
            val e2y = positions[c * 3 + 1] - positions[a * 3 + 1]
            val e2z = positions[c * 3 + 2] - positions[a * 3 + 2]
            // Cross product length is twice the triangle area: larger faces weigh more.
            val nx = e1y * e2z - e1z * e2y
            val ny = e1z * e2x - e1x * e2z
            val nz = e1x * e2y - e1y * e2x
            for (corner in intArrayOf(a, b, c)) {
                val g = groupOf[corner] * 3
                sums[g] += nx
                sums[g + 1] += ny
                sums[g + 2] += nz
            }
        }

        val normals = FloatArray(vertexCount * 3)
        for (v in 0 until vertexCount) {
            val g = groupOf[v] * 3
            val x = sums[g]
            val y = sums[g + 1]
            val z = sums[g + 2]
            val lengthSq = x * x + y * y + z * z
            if (lengthSq > 0f) {
                val inv = 1f / sqrt(lengthSq)
                normals[v * 3] = x * inv
                normals[v * 3 + 1] = y * inv
                normals[v * 3 + 2] = z * inv
            } else {
                normals[v * 3 + 1] = 1f
            }
        }
        return normals
    }
}
