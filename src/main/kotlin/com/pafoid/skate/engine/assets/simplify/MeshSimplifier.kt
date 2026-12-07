package com.pafoid.skate.engine.assets.simplify

import java.util.PriorityQueue
import kotlin.math.sqrt

/** [indices] reference the input vertices; [relativeError] is the largest collapse error over the mesh's extent. */
class SimplifiedMesh(val indices: IntArray, val relativeError: Float) {
    val triangleCount: Int get() = indices.size / 3
}

/**
 * Triangle mesh decimation by quadric-error edge collapse (AST-44). Each collapse moves one position onto a
 * neighbouring one that already exists, so every kept vertex keeps its exact attributes (UVs, normals, colours,
 * skin weights) and the result only needs new indices. Vertices that share a position but differ in attributes (UV or
 * normal seams) only collapse along their seam, open borders only along the border, and non-manifold edges never
 * collapse, so seams, silhouettes and holes keep their shape. Collapses that flip a triangle are refused.
 */
object MeshSimplifier {
    private const val BORDER_WEIGHT = 10.0
    private const val MIN_NORMAL_DOT = 0.2

    /**
     * Collapses until at most [targetTriangles] remain, no valid collapse is left, or the next one would exceed
     * [maxRelativeError] (an error distance as a fraction of the mesh's bounding-box diagonal).
     */
    fun simplify(
        positions: FloatArray,
        indices: IntArray,
        targetTriangles: Int,
        maxRelativeError: Float = Float.MAX_VALUE,
    ): SimplifiedMesh = Collapser(positions, indices).run(targetTriangles.coerceAtLeast(0), maxRelativeError)

    /** Triangle count for [ratio] (0..1] of [triangles], at least one triangle. */
    fun targetFor(triangles: Int, ratio: Float): Int {
        require(ratio > 0f && ratio <= 1f) { "Ratio must be in (0, 1], got $ratio" }
        return (triangles * ratio.toDouble()).toInt().coerceIn(1, triangles.coerceAtLeast(1))
    }

    private class Candidate(val cost: Double, val from: Int, val to: Int, val stamp: Int)

    private class Collapser(private val positions: FloatArray, indices: IntArray) {
        private val vertexCount = positions.size / 3
        private val posOf = IntArray(vertexCount)
        private val px: DoubleArray
        private val py: DoubleArray
        private val pz: DoubleArray
        private val corners = indices.copyOf()
        private val triCount = indices.size / 3
        private val triAlive = BooleanArray(triCount)
        private val trianglesOf: Array<MutableList<Int>>
        private val posAlive: BooleanArray
        private val stamp: IntArray
        private val quadrics: Array<Quadric>
        private val extent: Double
        private var alive = 0
        private val queue = PriorityQueue<Candidate>(compareBy { it.cost })

        init {
            require(indices.size % 3 == 0) { "Indices must be triangles" }
            val ids = HashMap<Triple<Float, Float, Float>, Int>()
            for (v in 0 until vertexCount) {
                val key = Triple(positions[v * 3] + 0f, positions[v * 3 + 1] + 0f, positions[v * 3 + 2] + 0f)
                posOf[v] = ids.getOrPut(key) { ids.size }
            }
            val n = ids.size
            px = DoubleArray(n); py = DoubleArray(n); pz = DoubleArray(n)
            for (v in 0 until vertexCount) {
                val p = posOf[v]
                px[p] = positions[v * 3].toDouble(); py[p] = positions[v * 3 + 1].toDouble(); pz[p] = positions[v * 3 + 2].toDouble()
            }
            trianglesOf = Array(n) { ArrayList(6) }
            posAlive = BooleanArray(n) { true }
            stamp = IntArray(n)
            quadrics = Array(n) { Quadric() }
            for (t in 0 until triCount) {
                val a = pos(t, 0); val b = pos(t, 1); val c = pos(t, 2)
                if (a == b || b == c || a == c) continue
                triAlive[t] = true
                alive++
                trianglesOf[a] += t; trianglesOf[b] += t; trianglesOf[c] += t
            }
            var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE; var minZ = Double.MAX_VALUE
            var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE; var maxZ = -Double.MAX_VALUE
            for (p in 0 until n) {
                minX = minOf(minX, px[p]); minY = minOf(minY, py[p]); minZ = minOf(minZ, pz[p])
                maxX = maxOf(maxX, px[p]); maxY = maxOf(maxY, py[p]); maxZ = maxOf(maxZ, pz[p])
            }
            extent = if (n == 0) 1.0 else sqrt(sq(maxX - minX) + sq(maxY - minY) + sq(maxZ - minZ)).takeIf { it > 0.0 } ?: 1.0
            buildQuadrics()
        }

        private fun pos(t: Int, k: Int) = posOf[corners[t * 3 + k]]

        private fun sq(v: Double) = v * v

        private fun buildQuadrics() {
            for (t in 0 until triCount) {
                if (!triAlive[t]) continue
                val a = pos(t, 0); val b = pos(t, 1); val c = pos(t, 2)
                val n = normal(a, b, c)
                val len = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
                if (len == 0.0) continue
                val nx = n[0] / len; val ny = n[1] / len; val nz = n[2] / len
                val d = -(nx * px[a] + ny * py[a] + nz * pz[a])
                val area = len / 2
                for (p in intArrayOf(a, b, c)) quadrics[p].addPlane(nx, ny, nz, d, area)
                for ((u, v) in arrayOf(a to b, b to c, c to a)) {
                    if (edgeTriangles(u, v) != 1) continue
                    // A plane through the border edge, perpendicular to the triangle, keeps the outline in place.
                    val ex = px[v] - px[u]; val ey = py[v] - py[u]; val ez = pz[v] - pz[u]
                    var bx = ey * nz - ez * ny; var by = ez * nx - ex * nz; var bz = ex * ny - ey * nx
                    val bl = sqrt(bx * bx + by * by + bz * bz)
                    if (bl == 0.0) continue
                    bx /= bl; by /= bl; bz /= bl
                    val bd = -(bx * px[u] + by * py[u] + bz * pz[u])
                    val w = BORDER_WEIGHT * (ex * ex + ey * ey + ez * ez)
                    quadrics[u].addPlane(bx, by, bz, bd, w)
                    quadrics[v].addPlane(bx, by, bz, bd, w)
                }
            }
        }

        private fun normal(a: Int, b: Int, c: Int, ax: Double = px[a], ay: Double = py[a], az: Double = pz[a]): DoubleArray {
            val ux = px[b] - ax; val uy = py[b] - ay; val uz = pz[b] - az
            val vx = px[c] - ax; val vy = py[c] - ay; val vz = pz[c] - az
            return doubleArrayOf(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx)
        }

        private fun hasPos(t: Int, p: Int) = pos(t, 0) == p || pos(t, 1) == p || pos(t, 2) == p

        private fun edgeTriangles(u: Int, v: Int): Int = trianglesOf[u].count { triAlive[it] && hasPos(it, v) }

        private fun neighbours(p: Int): Set<Int> {
            val out = HashSet<Int>()
            for (t in trianglesOf[p]) if (triAlive[t]) for (k in 0..2) pos(t, k).let { if (it != p) out += it }
            return out
        }

        private fun isBorder(p: Int): Boolean = neighbours(p).any { edgeTriangles(p, it) == 1 }

        private fun cost(from: Int, to: Int) = quadrics[from].errorSum(quadrics[to], px[to], py[to], pz[to])

        /** Queues the cheapest allowed collapse of [p], if any; one live entry per position keeps the queue small. */
        private fun queueBest(p: Int) {
            stamp[p]++
            if (!posAlive[p]) return
            var best: Candidate? = null
            for (q in neighbours(p)) {
                val c = cost(p, q)
                if (best != null && c >= best.cost) continue
                if (validCollapse(p, q) != null) best = Candidate(c, p, q, stamp[p])
            }
            best?.let { queue += it }
        }

        fun run(target: Int, maxRelativeError: Float): SimplifiedMesh {
            for (p in trianglesOf.indices) queueBest(p)
            val maxError = if (maxRelativeError == Float.MAX_VALUE) Double.MAX_VALUE else sq(maxRelativeError * extent)
            var worst = 0.0
            while (alive > target) {
                val c = queue.poll() ?: break
                if (!posAlive[c.from] || stamp[c.from] != c.stamp) continue
                val remap = if (posAlive[c.to]) validCollapse(c.from, c.to) else null
                if (remap == null || cost(c.from, c.to) != c.cost) {
                    queueBest(c.from)
                    continue
                }
                if (c.cost > maxError) break
                collapse(c.from, c.to, remap)
                worst = maxOf(worst, c.cost)
            }
            val out = IntArray(alive * 3)
            var i = 0
            for (t in 0 until triCount) if (triAlive[t]) for (k in 0..2) out[i++] = corners[t * 3 + k]
            return SimplifiedMesh(out, (sqrt(worst) / extent).toFloat())
        }

        /** The vertex each vertex at [from] becomes at [to], or null when the collapse is not allowed. */
        private fun validCollapse(from: Int, to: Int): Map<Int, Int>? {
            val shared = edgeTriangles(from, to)
            if (shared !in 1..2) return null
            val fromBorder = isBorder(from)
            if (fromBorder && shared != 1) return null
            if (!fromBorder && shared != 2) return null
            // Link condition: the two positions share exactly the neighbours of their shared triangles.
            if ((neighbours(from) intersect neighbours(to)).size != shared) return null

            val partners = HashMap<Int, MutableSet<Int>>()
            for (t in trianglesOf[from]) {
                if (!triAlive[t]) continue
                val a = (0..2).first { pos(t, it) == from }.let { corners[t * 3 + it] }
                val set = partners.getOrPut(a) { HashSet() }
                for (k in 0..2) if (pos(t, k) == to) set += corners[t * 3 + k]
            }
            val remap = HashMap<Int, Int>()
            for ((a, set) in partners) {
                // A vertex whose triangles never reach [to], or reach two different vertices there, would lose its
                // attributes (a seam that does not run along this edge).
                if (set.size != 1) return null
                remap[a] = set.first()
            }

            for (t in trianglesOf[from]) {
                if (!triAlive[t] || hasPos(t, to)) continue
                val k = (0..2).first { pos(t, it) == from }
                val a = pos(t, 0); val b = pos(t, 1); val c = pos(t, 2)
                val before = normal(a, b, c)
                val after = when (k) {
                    0 -> normal(a, b, c, px[to], py[to], pz[to])
                    1 -> normal(a, to, c)
                    else -> normal(a, b, to)
                }
                val lb = sqrt(before[0] * before[0] + before[1] * before[1] + before[2] * before[2])
                val la = sqrt(after[0] * after[0] + after[1] * after[1] + after[2] * after[2])
                if (la == 0.0 || lb == 0.0) return null
                if ((before[0] * after[0] + before[1] * after[1] + before[2] * after[2]) / (la * lb) < MIN_NORMAL_DOT) return null
            }
            return remap
        }

        private fun collapse(from: Int, to: Int, remap: Map<Int, Int>) {
            for (t in trianglesOf[from]) {
                if (!triAlive[t]) continue
                if (hasPos(t, to)) {
                    triAlive[t] = false
                    alive--
                    continue
                }
                for (k in 0..2) {
                    val v = corners[t * 3 + k]
                    if (posOf[v] == from) corners[t * 3 + k] = remap.getValue(v)
                }
                trianglesOf[to] += t
            }
            trianglesOf[from].clear()
            trianglesOf[to].removeAll { !triAlive[it] }
            posAlive[from] = false
            quadrics[to].add(quadrics[from])
            queueBest(to)
            for (p in neighbours(to)) queueBest(p)
        }
    }
}
