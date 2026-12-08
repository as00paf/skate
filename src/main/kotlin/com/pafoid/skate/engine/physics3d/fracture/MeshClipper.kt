package com.pafoid.skate.engine.physics3d.fracture

import com.pafoid.skate.engine.physics3d.LongSet
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Clips a closed [WorkMesh] by a plane and caps the hole (PHY-29 §6.4.2 step 3). Keeps the side where `n·x ≤ c`; the
 * caps face `+n`, get [capMaterial] and planar UVs at 1 UV per metre. Cut points are shared per input edge, and caps
 * are built from the surface's open edges, so a closed input gives a closed result.
 */
internal object MeshClipper {

    /** The clipped mesh: [mesh] itself when nothing is cut away, null when nothing is left. */
    fun clip(mesh: WorkMesh, nx: Double, ny: Double, nz: Double, c: Double, eps: Double, capMaterial: Int): WorkMesh? {
        val count = mesh.posCount
        val d = DoubleArray(count)
        var anyOut = false
        var anyIn = false
        for (i in 0 until count) {
            var v = nx * mesh.x(i) + ny * mesh.y(i) + nz * mesh.z(i) - c
            if (abs(v) <= eps) v = 0.0
            d[i] = v
            if (v > 0.0) anyOut = true else anyIn = true
        }
        if (!anyOut) return mesh
        if (!anyIn) return null

        val out = WorkMesh(mesh.pool, mesh.triCount)
        val remap = IntArray(count) { -1 }
        val cuts = LongIntMap(64)
        // Output positions on the cut plane: only edges between two of them can be left open
        val onPlane = BoolList()
        fun keep(i: Int): Int {
            if (remap[i] < 0) {
                remap[i] = out.addPos(mesh.x(i), mesh.y(i), mesh.z(i))
                onPlane.add(d[i] == 0.0)
            }
            return remap[i]
        }
        fun cut(inside: Int, outside: Int): Int {
            if (d[inside] == 0.0) return keep(inside)
            val key = edgeKey(minOf(inside, outside), maxOf(inside, outside))
            val existing = cuts.get(key)
            if (existing >= 0) return existing
            val t = d[inside] / (d[inside] - d[outside])
            val id = out.addPos(
                mesh.x(inside) + (mesh.x(outside) - mesh.x(inside)) * t,
                mesh.y(inside) + (mesh.y(outside) - mesh.y(inside)) * t,
                mesh.z(inside) + (mesh.z(outside) - mesh.z(inside)) * t,
            )
            cuts.put(key, id)
            onPlane.add(true)
            return id
        }

        val polyPos = IntArray(4)
        val polyCorner = IntArray(4)
        for (t in 0 until mesh.triCount) {
            val base = t * 3
            val i0 = mesh.tris[base]
            val i1 = mesh.tris[base + 1]
            val i2 = mesh.tris[base + 2]
            val in0 = d[i0] <= 0.0
            val in1 = d[i1] <= 0.0
            val in2 = d[i2] <= 0.0
            if (!in0 && !in1 && !in2) continue
            if (in0 && in1 && in2) {
                out.tris.add(keep(i0)); out.tris.add(keep(i1)); out.tris.add(keep(i2))
                out.corners.add(mesh.corners[base]); out.corners.add(mesh.corners[base + 1]); out.corners.add(mesh.corners[base + 2])
                out.mats.add(mesh.mats[t])
                continue
            }
            // Sutherland-Hodgman over the triangle's corners
            var n = 0
            for (k in 0 until 3) {
                val cur = mesh.tris[base + k]
                val next = mesh.tris[base + (k + 1) % 3]
                val curIn = d[cur] <= 0.0
                val nextIn = d[next] <= 0.0
                if (curIn && (n == 0 || polyPos[n - 1] != keep(cur))) {
                    polyPos[n] = keep(cur)
                    polyCorner[n] = mesh.corners[base + k]
                    n++
                }
                if (curIn != nextIn) {
                    val s = d[cur] / (d[cur] - d[next])
                    val p = if (curIn) cut(cur, next) else cut(next, cur)
                    if (n == 0 || polyPos[n - 1] != p) {
                        polyPos[n] = p
                        polyCorner[n] = blend(out, mesh.corners[base + k], mesh.corners[base + (k + 1) % 3], s)
                        n++
                    }
                }
            }
            if (n > 1 && polyPos[n - 1] == polyPos[0]) n--
            if (n < 3) continue
            for (k in 1 until n - 1) {
                val a = polyPos[0]
                val b = polyPos[k]
                val q = polyPos[k + 1]
                if (a == b || b == q || a == q) continue
                out.tris.add(a); out.tris.add(b); out.tris.add(q)
                out.corners.add(polyCorner[0]); out.corners.add(polyCorner[k]); out.corners.add(polyCorner[k + 1])
                out.mats.add(mesh.mats[t])
            }
        }
        if (out.triCount == 0) return null
        cap(out, onPlane, nx, ny, nz, capMaterial)
        return out
    }

    /** Closes [mesh]'s open edges (all on the cut plane) with triangles facing `+n`. */
    private fun cap(mesh: WorkMesh, onPlane: BoolList, nx: Double, ny: Double, nz: Double, capMaterial: Int) {
        val candidates = IntList()
        val directed = LongSet()
        for (t in 0 until mesh.triCount) {
            for (k in 0 until 3) {
                val a = mesh.tris[t * 3 + k]
                val b = mesh.tris[t * 3 + (k + 1) % 3]
                if (onPlane[a] && onPlane[b]) {
                    directed.add(edgeKey(a, b))
                    candidates.add(a); candidates.add(b)
                }
            }
        }
        // The cap runs each open edge the other way
        val from = IntList()
        val to = IntList()
        for (e in 0 until candidates.size step 2) {
            val a = candidates[e]
            val b = candidates[e + 1]
            if (!directed.contains(edgeKey(b, a))) { from.add(b); to.add(a) }
        }
        if (from.size == 0) return
        val loops = chain(from, to)
        if (loops.isEmpty()) return

        // Plane basis with u × v = n
        val ax = abs(nx); val ay = abs(ny); val az = abs(nz)
        val hx: Double; val hy: Double; val hz: Double
        if (ax <= ay && ax <= az) { hx = 1.0; hy = 0.0; hz = 0.0 } else if (ay <= az) { hx = 0.0; hy = 1.0; hz = 0.0 } else { hx = 0.0; hy = 0.0; hz = 1.0 }
        var ux = hy * nz - hz * ny
        var uy = hz * nx - hx * nz
        var uz = hx * ny - hy * nx
        val ul = sqrt(ux * ux + uy * uy + uz * uz)
        ux /= ul; uy /= ul; uz /= ul
        val vx = ny * uz - nz * uy
        val vy = nz * ux - nx * uz
        val vz = nx * uy - ny * ux
        val px = DoubleArray(mesh.posCount)
        val py = DoubleArray(mesh.posCount)
        for (loop in loops) for (p in loop) {
            px[p] = mesh.x(p) * ux + mesh.y(p) * uy + mesh.z(p) * uz
            py[p] = mesh.x(p) * vx + mesh.y(p) * vy + mesh.z(p) * vz
        }
        val triangles = CapTriangulator.triangulate(loops, px, py)
        // One cap corner per point: the plane's normal and planar UVs
        val capCorner = IntArray(mesh.posCount) { -1 }
        for (i in 0 until triangles.size step 3) {
            for (k in 0 until 3) {
                val p = triangles[i + k]
                if (capCorner[p] < 0) capCorner[p] = mesh.addCorner(nx, ny, nz, px[p], py[p])
                mesh.tris.add(p)
                mesh.corners.add(capCorner[p])
            }
            mesh.mats.add(capMaterial)
        }
    }

    /** Chains directed edges into closed loops, in edge order; an edge that does not close a loop is dropped. */
    private fun chain(from: IntList, to: IntList): List<IntArray> {
        val outgoing = HashMap<Int, IntList>()
        for (e in 0 until from.size) outgoing.getOrPut(from[e]) { IntList(2) }.add(e)
        val used = BooleanArray(from.size)
        val loops = ArrayList<IntArray>()
        for (start in 0 until from.size) {
            if (used[start]) continue
            used[start] = true
            val loop = IntList()
            loop.add(from[start])
            var cur = to[start]
            var closed = false
            var guard = from.size
            while (guard-- > 0) {
                if (cur == from[start]) { closed = true; break }
                loop.add(cur)
                val options = outgoing[cur] ?: break
                var next = -1
                for (i in 0 until options.size) if (!used[options[i]]) { next = options[i]; break }
                if (next < 0) break
                used[next] = true
                cur = to[next]
            }
            if (closed && loop.size >= 3) loops += loop.toArray()
        }
        return loops
    }

    /** A new corner [s] of the way from corner [a] to [b], its normal normalized. */
    private fun blend(mesh: WorkMesh, a: Int, b: Int, s: Double): Int {
        val nx = mesh.attr(a, 0) + (mesh.attr(b, 0) - mesh.attr(a, 0)) * s
        val ny = mesh.attr(a, 1) + (mesh.attr(b, 1) - mesh.attr(a, 1)) * s
        val nz = mesh.attr(a, 2) + (mesh.attr(b, 2) - mesh.attr(a, 2)) * s
        val l = sqrt(nx * nx + ny * ny + nz * nz)
        val k = if (l > 0.0) 1.0 / l else 1.0
        return mesh.addCorner(
            nx * k, ny * k, nz * k,
            mesh.attr(a, 3) + (mesh.attr(b, 3) - mesh.attr(a, 3)) * s,
            mesh.attr(a, 4) + (mesh.attr(b, 4) - mesh.attr(a, 4)) * s,
        )
    }
}
