package com.pafoid.skate.engine.physics3d.fracture

/**
 * Triangulates the cap of a plane cut (PHY-29 §6.4.2 step 3): counter-clockwise outer loops, each with the
 * clockwise loops inside it as holes (a cut through a ring), bridged into one polygon and ear-clipped. Points are 2D
 * coordinates on the plane, by position id.
 */
internal object CapTriangulator {

    /** Three position ids per triangle, counter-clockwise like the outer loops. */
    fun triangulate(loops: List<IntArray>, px: DoubleArray, py: DoubleArray): IntArray {
        val outers = ArrayList<IntArray>()
        val outerAreas = ArrayList<Double>()
        val holes = ArrayList<IntArray>()
        for (loop in loops) {
            val area = area(loop, px, py)
            if (area > 0.0) { outers += loop; outerAreas += area } else if (area < 0.0) holes += loop
        }
        val holesOf = List(outers.size) { ArrayList<IntArray>() }
        for (hole in holes) {
            // The smallest outer loop around the hole's first point
            var best = -1
            for (o in outers.indices) {
                if (contains(outers[o], px[hole[0]], py[hole[0]], px, py) && (best < 0 || outerAreas[o] < outerAreas[best])) best = o
            }
            if (best >= 0) holesOf[best] += hole
        }
        val result = IntList()
        for (o in outers.indices) {
            var polygon = outers[o]
            // Rightmost holes first, so each bridge sees the polygon with the holes to its right merged
            val sorted = holesOf[o].sortedByDescending { hole -> hole.maxOf { px[it] } }
            for (hole in sorted) polygon = bridge(polygon, hole, sorted, px, py) ?: polygon
            earClip(polygon, px, py, result)
        }
        return result.toArray()
    }

    private fun area(loop: IntArray, px: DoubleArray, py: DoubleArray): Double {
        var a = 0.0
        for (i in loop.indices) {
            val p = loop[i]
            val q = loop[(i + 1) % loop.size]
            a += px[p] * py[q] - px[q] * py[p]
        }
        return a / 2.0
    }

    private fun contains(loop: IntArray, x: Double, y: Double, px: DoubleArray, py: DoubleArray): Boolean {
        var inside = false
        var j = loop.size - 1
        for (i in loop.indices) {
            val xi = px[loop[i]]; val yi = py[loop[i]]
            val xj = px[loop[j]]; val yj = py[loop[j]]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** [polygon] with [hole] spliced in through a bridge from the hole's rightmost point to a visible polygon point. */
    private fun bridge(polygon: IntArray, hole: IntArray, holes: List<IntArray>, px: DoubleArray, py: DoubleArray): IntArray? {
        var m = 0
        for (i in hole.indices) if (px[hole[i]] > px[hole[m]]) m = i
        val mp = hole[m]
        // Polygon points by distance to the hole's point, nearest first (stable: index order breaks ties)
        val order = polygon.indices.sortedBy { i -> dist2(px, py, polygon[i], mp) }
        for (vi in order) {
            val v = polygon[vi]
            if (blocked(v, mp, polygon, px, py) || holes.any { blocked(v, mp, it, px, py) }) continue
            val out = IntList(polygon.size + hole.size + 2)
            for (i in 0..vi) out.add(polygon[i])
            for (k in 0..hole.size) out.add(hole[(m + k) % hole.size])
            out.add(v)
            for (i in vi + 1 until polygon.size) out.add(polygon[i])
            return out.toArray()
        }
        return null
    }

    /** True when segment a–b properly crosses an edge of [loop] (edges touching a or b don't count). */
    private fun blocked(a: Int, b: Int, loop: IntArray, px: DoubleArray, py: DoubleArray): Boolean {
        for (i in loop.indices) {
            val c = loop[i]
            val d = loop[(i + 1) % loop.size]
            if (same(c, a, px, py) || same(c, b, px, py) || same(d, a, px, py) || same(d, b, px, py)) continue
            if (crosses(px[a], py[a], px[b], py[b], px[c], py[c], px[d], py[d])) return true
        }
        return false
    }

    private fun crosses(ax: Double, ay: Double, bx: Double, by: Double, cx: Double, cy: Double, dx: Double, dy: Double): Boolean {
        val d1 = cross(cx, cy, dx, dy, ax, ay)
        val d2 = cross(cx, cy, dx, dy, bx, by)
        val d3 = cross(ax, ay, bx, by, cx, cy)
        val d4 = cross(ax, ay, bx, by, dx, dy)
        return ((d1 > 0.0) != (d2 > 0.0)) && ((d3 > 0.0) != (d4 > 0.0)) && d1 != 0.0 && d2 != 0.0 && d3 != 0.0 && d4 != 0.0
    }

    /**
     * Ear clipping of a counter-clockwise polygon (which may repeat points along its bridges) into [out]. Straight
     * points (a cut across a subdivided face leaves many) go first as flat triangles, so the ear search only sees the
     * polygon's corners.
     */
    private fun earClip(polygon: IntArray, px: DoubleArray, py: DoubleArray, out: IntList) {
        var v = polygon.copyOf()
        var n = v.size
        // Straight points: one pass around the ring, re-checking a neighbour after each removal
        var i = 0
        var sinceRemoval = 0
        while (n > 3 && sinceRemoval < n) {
            val prev = v[(i + n - 1) % n]; val cur = v[i]; val next = v[(i + 1) % n]
            if (straight(prev, cur, next, px, py)) {
                emit(prev, cur, next, out)
                v = remove(v, n, i)
                n--
                // The previous point has a new neighbour: check it again
                i = (i - 1 + n) % n
                sinceRemoval = 0
            } else {
                i = (i + 1) % n
                sinceRemoval++
            }
        }
        while (n > 3) {
            var clipped = -1
            // A proper ear: convex, with no other point inside
            for (k in 0 until n) {
                val a = v[(k + n - 1) % n]; val b = v[k]; val c = v[(k + 1) % n]
                if (cross(px[a], py[a], px[b], py[b], px[c], py[c]) <= 0.0) continue
                var empty = true
                for (j in 0 until n) {
                    val p = v[j]
                    if (same(p, a, px, py) || same(p, b, px, py) || same(p, c, px, py)) continue
                    if (inTriangle(px[p], py[p], a, b, c, px, py)) { empty = false; break }
                }
                if (empty) { clipped = k; break }
            }
            // None (rounding, or a ring touching itself): take a straight point if any, else the first point
            if (clipped < 0) {
                for (k in 0 until n) if (straight(v[(k + n - 1) % n], v[k], v[(k + 1) % n], px, py)) { clipped = k; break }
            }
            if (clipped < 0) clipped = 0
            emit(v[(clipped + n - 1) % n], v[clipped], v[(clipped + 1) % n], out)
            v = remove(v, n, clipped)
            n--
        }
        if (n == 3) emit(v[0], v[1], v[2], out)
    }

    private fun emit(a: Int, b: Int, c: Int, out: IntList) {
        if (a != b && b != c && a != c) { out.add(a); out.add(b); out.add(c) }
    }

    private fun remove(v: IntArray, n: Int, at: Int): IntArray = IntArray(n - 1) { k -> v[if (k < at) k else k + 1] }

    /** True when b lies on the line through a and c (within rounding of the plane projection). */
    private fun straight(a: Int, b: Int, c: Int, px: DoubleArray, py: DoubleArray): Boolean {
        val abx = px[b] - px[a]; val aby = py[b] - py[a]
        val bcx = px[c] - px[b]; val bcy = py[c] - py[b]
        val cr = abx * bcy - aby * bcx
        val scale = (abx * abx + aby * aby) * (bcx * bcx + bcy * bcy)
        return cr * cr <= STRAIGHT_TOLERANCE * STRAIGHT_TOLERANCE * scale
    }

    private fun inTriangle(x: Double, y: Double, a: Int, b: Int, c: Int, px: DoubleArray, py: DoubleArray): Boolean =
        cross(px[a], py[a], px[b], py[b], x, y) >= 0.0 &&
            cross(px[b], py[b], px[c], py[c], x, y) >= 0.0 &&
            cross(px[c], py[c], px[a], py[a], x, y) >= 0.0

    /** Twice the signed area of triangle (a, b, c): positive when counter-clockwise. */
    private fun cross(ax: Double, ay: Double, bx: Double, by: Double, cx: Double, cy: Double): Double =
        (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)

    private fun same(p: Int, q: Int, px: DoubleArray, py: DoubleArray) = p == q || (px[p] == px[q] && py[p] == py[q])

    private fun dist2(px: DoubleArray, py: DoubleArray, p: Int, q: Int): Double {
        val dx = px[p] - px[q]
        val dy = py[p] - py[q]
        return dx * dx + dy * dy
    }

    private const val STRAIGHT_TOLERANCE = 1e-9
}
