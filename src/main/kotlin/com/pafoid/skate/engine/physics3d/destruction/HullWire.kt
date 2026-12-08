package com.pafoid.skate.engine.physics3d.destruction

import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.max

/**
 * The wireframe of a convex hull given by its points (a `.skfracture` piece's `hull`, ≤ 64 points): the edges of its
 * faces, with coplanar triangles merged so a box shows 12 edges, not its diagonals. Pure; runs once per piece (cubic in
 * the point count), so callers cache the result ([of]).
 */
object HullWire {
    /** Edges as pairs of indices into [points], smaller index first, each once. Fewer than 4 points give none. */
    fun edges(points: List<Vector3f>): List<Pair<Int, Int>> {
        val n = points.size
        if (n < 4) return emptyList()
        var extent = 0f
        for (p in points) extent = max(extent, max(abs(p.x - points[0].x), max(abs(p.y - points[0].y), abs(p.z - points[0].z))))
        if (extent <= 0f) return emptyList()
        val eps = extent * 1e-4f
        val planes = ArrayList<FloatArray>() // nx, ny, nz, d
        val u = Vector3f()
        val v = Vector3f()
        val normal = Vector3f()
        for (i in 0 until n) for (j in i + 1 until n) for (k in j + 1 until n) {
            points[j].sub(points[i], u)
            points[k].sub(points[i], v)
            u.cross(v, normal)
            if (normal.length() < eps * extent) continue
            normal.normalize()
            val d = normal.dot(points[i])
            var above = false
            var below = false
            for (m in 0 until n) {
                val s = normal.dot(points[m]) - d
                if (s > eps) above = true else if (s < -eps) below = true
                if (above && below) break
            }
            if (above && below) continue
            if (above) normal.negate() // outward: every point on or below the plane
            val plane = floatArrayOf(normal.x, normal.y, normal.z, if (above) -d else d)
            if (planes.none { abs(it[0] - plane[0]) < 1e-3f && abs(it[1] - plane[1]) < 1e-3f && abs(it[2] - plane[2]) < 1e-3f && abs(it[3] - plane[3]) < eps }) {
                planes += plane
            }
        }
        val edges = LinkedHashSet<Pair<Int, Int>>()
        for (plane in planes) {
            val nrm = Vector3f(plane[0], plane[1], plane[2])
            val on = (0 until n).filter { abs(nrm.dot(points[it]) - plane[3]) <= eps }
            val ring = polygon(points, on, nrm)
            for (a in ring.indices) {
                val p = ring[a]
                val q = ring[(a + 1) % ring.size]
                if (p != q) edges += if (p < q) p to q else q to p
            }
        }
        return edges.toList()
    }

    /** The convex outline of the coplanar points [on] (indices into [points]) on a plane of normal [normal], in order. */
    private fun polygon(points: List<Vector3f>, on: List<Int>, normal: Vector3f): List<Int> {
        val axisU = if (abs(normal.x) < 0.9f) Vector3f(1f, 0f, 0f).cross(normal).normalize() else Vector3f(0f, 1f, 0f).cross(normal).normalize()
        val axisV = Vector3f(normal).cross(axisU)
        val flat = on.map { Triple(it, points[it].dot(axisU), points[it].dot(axisV)) }
            .sortedWith(compareBy<Triple<Int, Float, Float>>({ it.second }, { it.third }))
        if (flat.size < 3) return flat.map { it.first }
        fun cross(o: Triple<Int, Float, Float>, a: Triple<Int, Float, Float>, b: Triple<Int, Float, Float>) =
            (a.second - o.second) * (b.third - o.third) - (a.third - o.third) * (b.second - o.second)
        // Andrew's monotone chain; collinear points are dropped
        val hull = ArrayList<Triple<Int, Float, Float>>()
        for (pass in 0..1) {
            val start = hull.size
            for (p in if (pass == 0) flat else flat.asReversed()) {
                while (hull.size >= start + 2 && cross(hull[hull.size - 2], hull[hull.size - 1], p) <= 0f) hull.removeAt(hull.size - 1)
                hull += p
            }
            hull.removeAt(hull.size - 1)
        }
        return hull.map { it.first }
    }

    private val cache = ArrayDeque<Pair<FractureData, List<List<Pair<Int, Int>>>>>()

    /** The edges of every piece of [fracture], kept for the last few fracture files shown. Main thread. */
    fun of(fracture: FractureData): List<List<Pair<Int, Int>>> {
        cache.firstOrNull { it.first === fracture }?.let { return it.second }
        val wires = fracture.pieces.map { edges(it.hull) }
        cache.addFirst(fracture to wires)
        while (cache.size > CACHED) cache.removeLast()
        return wires
    }

    private const val CACHED = 8
}
