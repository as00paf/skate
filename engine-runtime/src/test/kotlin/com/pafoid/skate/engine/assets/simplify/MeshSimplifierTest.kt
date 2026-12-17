package com.pafoid.skate.engine.assets.simplify

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sqrt

class MeshSimplifierTest {

    private class Mesh(val positions: FloatArray, val indices: IntArray, val uvs: FloatArray = FloatArray(0))

    /** Unit square in XZ, [n] x [n] quads; with [seam], the column x = 0.5 is split into two UV islands. */
    private fun grid(n: Int, seam: Boolean = false): Mesh {
        val pos = ArrayList<Float>(); val uv = ArrayList<Float>()
        val ids = HashMap<Triple<Int, Int, Int>, Int>()
        fun vertex(i: Int, j: Int, side: Int): Int = ids.getOrPut(Triple(i, j, side)) {
            pos += i.toFloat() / n; pos += 0f; pos += j.toFloat() / n
            uv += i.toFloat() / n + side * 10f; uv += j.toFloat() / n
            pos.size / 3 - 1
        }
        val idx = ArrayList<Int>()
        for (i in 0 until n) for (j in 0 until n) {
            val side = if (seam && i >= n / 2) 1 else 0
            val a = vertex(i, j, side); val b = vertex(i + 1, j, side); val c = vertex(i + 1, j + 1, side); val d = vertex(i, j + 1, side)
            idx += listOf(a, d, c, a, c, b)
        }
        return Mesh(pos.toFloatArray(), idx.toIntArray(), uv.toFloatArray())
    }

    /** Icosphere of radius 1 with [subdivisions] levels, outward-facing, one vertex per position. */
    private fun sphere(subdivisions: Int): Mesh {
        val t = (1f + sqrt(5f)) / 2f
        val pos = arrayListOf(
            floatArrayOf(-1f, t, 0f), floatArrayOf(1f, t, 0f), floatArrayOf(-1f, -t, 0f), floatArrayOf(1f, -t, 0f),
            floatArrayOf(0f, -1f, t), floatArrayOf(0f, 1f, t), floatArrayOf(0f, -1f, -t), floatArrayOf(0f, 1f, -t),
            floatArrayOf(t, 0f, -1f), floatArrayOf(t, 0f, 1f), floatArrayOf(-t, 0f, -1f), floatArrayOf(-t, 0f, 1f),
        ).map { normalize(it) }.toMutableList()
        var faces = listOf(
            intArrayOf(0, 11, 5), intArrayOf(0, 5, 1), intArrayOf(0, 1, 7), intArrayOf(0, 7, 10), intArrayOf(0, 10, 11),
            intArrayOf(1, 5, 9), intArrayOf(5, 11, 4), intArrayOf(11, 10, 2), intArrayOf(10, 7, 6), intArrayOf(7, 1, 8),
            intArrayOf(3, 9, 4), intArrayOf(3, 4, 2), intArrayOf(3, 2, 6), intArrayOf(3, 6, 8), intArrayOf(3, 8, 9),
            intArrayOf(4, 9, 5), intArrayOf(2, 4, 11), intArrayOf(6, 2, 10), intArrayOf(8, 6, 7), intArrayOf(9, 8, 1),
        )
        repeat(subdivisions) {
            val mid = HashMap<Pair<Int, Int>, Int>()
            fun m(a: Int, b: Int): Int = mid.getOrPut(minOf(a, b) to maxOf(a, b)) {
                pos += normalize(FloatArray(3) { (pos[a][it] + pos[b][it]) / 2f }); pos.size - 1
            }
            faces = faces.flatMap { (a, b, c) ->
                val ab = m(a, b); val bc = m(b, c); val ca = m(c, a)
                listOf(intArrayOf(a, ab, ca), intArrayOf(b, bc, ab), intArrayOf(c, ca, bc), intArrayOf(ab, bc, ca))
            }
        }
        return Mesh(pos.flatMap { it.toList() }.toFloatArray(), faces.flatMap { it.toList() }.toIntArray())
    }

    private fun normalize(v: FloatArray): FloatArray {
        val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); return floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
    }

    private fun corner(m: Mesh, idx: IntArray, t: Int, k: Int) = FloatArray(3) { m.positions[idx[t * 3 + k] * 3 + it] }

    private fun cross(m: Mesh, idx: IntArray, t: Int): FloatArray {
        val a = corner(m, idx, t, 0); val b = corner(m, idx, t, 1); val c = corner(m, idx, t, 2)
        val u = FloatArray(3) { b[it] - a[it] }; val v = FloatArray(3) { c[it] - a[it] }
        return floatArrayOf(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
    }

    private fun area(m: Mesh, idx: IntArray): Double = (0 until idx.size / 3).sumOf { t ->
        val c = cross(m, idx, t); sqrt((c[0] * c[0] + c[1] * c[1] + c[2] * c[2]).toDouble()) / 2
    }

    @Test
    fun FlatGrid_CollapsesToAFewTrianglesWithoutErrorOrAreaLoss() {
        val g = grid(8)
        val r = MeshSimplifier.simplify(g.positions, g.indices, 2)
        assertTrue(r.triangleCount <= 4, "flat grid should reduce to its corners, got ${r.triangleCount}")
        assertEquals(1.0, area(g, r.indices), 1e-4)
        assertTrue(r.relativeError < 1e-4f, "no error on a plane, got ${r.relativeError}")
        for (t in 0 until r.triangleCount) assertTrue(cross(g, r.indices, t)[1] > 0f, "no flipped or degenerate triangle")
    }

    @Test
    fun Sphere_ReachesTheTargetRatio() {
        val s = sphere(3)
        val total = s.indices.size / 3
        for (ratio in listOf(0.5f, 0.25f, 0.1f)) {
            val target = MeshSimplifier.targetFor(total, ratio)
            val r = MeshSimplifier.simplify(s.positions, s.indices, target)
            assertTrue(r.triangleCount in (target - 2)..target, "ratio $ratio: ${r.triangleCount} for target $target")
        }
    }

    @Test
    fun Sphere_KeepsItsShapeAndFacesOutward() {
        val s = sphere(3)
        val r = MeshSimplifier.simplify(s.positions, s.indices, MeshSimplifier.targetFor(s.indices.size / 3, 0.25f))
        var minCentroidRadius = Float.MAX_VALUE
        for (t in 0 until r.triangleCount) {
            val c = FloatArray(3) { k -> (0..2).sumOf { corner(s, r.indices, t, it)[k].toDouble() }.toFloat() / 3f }
            minCentroidRadius = minOf(minCentroidRadius, sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2]))
            val n = cross(s, r.indices, t)
            assertTrue(n[0] * c[0] + n[1] * c[1] + n[2] * c[2] > 0f, "triangle $t faces inward")
        }
        assertTrue(minCentroidRadius > 0.9f, "a quarter of the triangles still looks round, worst centroid $minCentroidRadius")
        val fullArea = area(s, s.indices)
        assertTrue(abs(area(s, r.indices) - fullArea) / fullArea < 0.05, "surface area kept within 5%")
        assertTrue(r.relativeError > 0f && r.relativeError < 0.05f, "error reported, got ${r.relativeError}")
    }

    @Test
    fun MaxError_StopsBeforeTheShapeChanges() {
        val s = sphere(3)
        val free = MeshSimplifier.simplify(s.positions, s.indices, 10)
        val bounded = MeshSimplifier.simplify(s.positions, s.indices, 10, maxRelativeError = 0.002f)
        assertTrue(bounded.triangleCount > free.triangleCount, "${bounded.triangleCount} vs ${free.triangleCount}")
        assertTrue(bounded.relativeError <= 0.002f)
    }

    @Test
    fun UvSeam_NoTriangleMixesTheTwoIslands() {
        val g = grid(8, seam = true)
        val r = MeshSimplifier.simplify(g.positions, g.indices, 2, maxRelativeError = 1e-4f)
        assertTrue(r.triangleCount < g.indices.size / 3 / 4, "still reduces, got ${r.triangleCount}")
        for (t in 0 until r.triangleCount) {
            val islands = (0..2).map { g.uvs[r.indices[t * 3 + it] * 2] >= 5f }.toSet()
            assertEquals(1, islands.size, "triangle $t mixes both UV islands")
        }
        assertEquals(1.0, area(g, r.indices), 1e-4)
    }

    @Test
    fun Result_OnlyReferencesInputVertices_AndRatioIsValidated() {
        val s = sphere(2)
        val r = MeshSimplifier.simplify(s.positions, s.indices, 40)
        assertTrue(r.indices.all { it in 0 until s.positions.size / 3 })
        assertEquals(s.indices.size / 3, MeshSimplifier.simplify(s.positions, s.indices, Int.MAX_VALUE).triangleCount)
        assertEquals(1, MeshSimplifier.targetFor(10, 0.01f))
        assertThrows(IllegalArgumentException::class.java) { MeshSimplifier.targetFor(10, 0f) }
        assertThrows(IllegalArgumentException::class.java) { MeshSimplifier.targetFor(10, 1.5f) }
    }
}
