package com.pafoid.skate.engine.physics3d.fracture

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Clips a closed mesh by planes and caps each hole (PHY-29 §6.4.2 step 3). Each clip keeps the side where `n·x ≤ c`;
 * caps face `+n`, get the cap material and planar UVs at 1 UV per metre. Cut points are shared per edge, and caps are
 * built from the surface's open edges, so a closed input gives a closed result.
 *
 * The cell is clipped in place (PHY-50): [begin] loads a mesh, each [clip] rewrites only the triangles it cuts or
 * removes, and [result] hands back the cell with its points numbered in first-use order. Triangles keep their order
 * (a cut triangle's pieces take its place, caps go last), which is what makes the result the same as copying the mesh
 * at every clip. One clipper serves one fracture at a time, on one thread.
 */
internal class MeshClipper(private val pool: DoubleList) {
    enum class Outcome { UNCHANGED, CUT, EMPTY }

    // The cell: positions (append-only), and triangle slots linked in surface order
    private var pos = DoubleList(4096)
    private var dead = BooleanArray(0)
    private var deadCount = 0
    private var triPos = IntList(4096)
    private var triCorner = IntList(4096)
    private var triMat = IntList(1024)
    private var nextTri = IntList(1024)

    // The other half of each list, for compacting
    private var spareTriPos = IntList(4096)
    private var spareTriCorner = IntList(4096)
    private var spareTriMat = IntList(1024)
    private var spareNextTri = IntList(1024)
    private var newId = IntArray(0)
    private var head = -1
    private var tail = -1
    private var live = 0

    // Per clip
    private var d = DoubleArray(0)
    private var onPlane = BooleanArray(0)
    private val cuts = LongIntMap(256)
    private val touched = IntList(256)
    private val polyPos = IntArray(4)
    private val polyCorner = IntArray(4)
    private var stamp = 0

    // Cap scratch
    private val candidates = IntList(256)
    private val directed = LongIntMap(512)
    private val from = IntList(128)
    private val to = IntList(128)
    private var px = DoubleArray(0)
    private var py = DoubleArray(0)
    private var capCorner = IntArray(0)
    private var capStamp = IntArray(0)
    private var firstOut = IntArray(0)
    private var lastOut = IntArray(0)
    private var outStamp = IntArray(0)
    private var nextOut = IntArray(0)
    private var used = BooleanArray(0)

    // Result
    private val output = WorkMesh(pool, 1024)
    private var remap = IntArray(0)
    private var remapStamp = IntArray(0)
    private val weldMap = PosMap(1024)

    private val posCount: Int get() = pos.size / 3

    /**
     * Loads [mesh] (whose corners live in this clipper's pool) as the cell to clip, without the triangles marked in
     * [drop]. Points only dropped triangles use are dead from the start.
     */
    fun begin(mesh: WorkMesh, drop: BooleanArray? = null) {
        pos.clear(); triPos.clear(); triCorner.clear(); triMat.clear(); nextTri.clear()
        val p = mesh.pos.data
        for (i in 0 until mesh.pos.size) pos.add(p[i])
        if (dead.size < posCount) dead = BooleanArray(maxOf(posCount, dead.size * 2))
        dead.fill(true, 0, posCount)
        val t = mesh.tris.data
        val c = mesh.corners.data
        val m = mesh.mats.data
        for (i in 0 until mesh.triCount) {
            if (drop != null && drop[i]) continue
            val a = t[i * 3]; val b = t[i * 3 + 1]; val q = t[i * 3 + 2]
            triPos.add(a, b, q)
            dead[a] = false; dead[b] = false; dead[q] = false
            triCorner.add(c[i * 3], c[i * 3 + 1], c[i * 3 + 2])
            triMat.add(m[i])
        }
        live = triMat.size
        for (i in 0 until live) nextTri.add(if (i + 1 < live) i + 1 else -1)
        deadCount = 0
        for (i in 0 until posCount) if (dead[i]) deadCount++
        head = if (live > 0) 0 else -1
        tail = live - 1
    }

    /** Farthest live point of the cell from (x, y, z), or more (points cut away earlier never count). */
    fun radiusAround(x: Double, y: Double, z: Double): Double {
        var r2 = 0.0
        val p = pos.data
        for (i in 0 until posCount) {
            if (dead[i]) continue
            val dx = p[i * 3] - x; val dy = p[i * 3 + 1] - y; val dz = p[i * 3 + 2] - z
            val q = dx * dx + dy * dy + dz * dz
            if (q > r2) r2 = q
        }
        return sqrt(r2)
    }

    fun clip(nx: Double, ny: Double, nz: Double, c: Double, eps: Double, capMaterial: Int): Outcome {
        val count = posCount
        if (d.size < count) d = DoubleArray(maxOf(count, d.size * 2))
        ensurePoints(count)
        val p = pos.data
        var anyOut = false
        for (i in 0 until count) {
            var v = nx * p[i * 3] + ny * p[i * 3 + 1] + nz * p[i * 3 + 2] - c
            if (abs(v) <= eps) v = 0.0
            d[i] = v
            onPlane[i] = v == 0.0
            // A live point outside is no longer used once this clip is done
            if (v > 0.0 && !dead[i]) { dead[i] = true; deadCount++; anyOut = true }
        }
        // Every live triangle's points are live: with none outside, nothing changes
        if (!anyOut) return Outcome.UNCHANGED
        if (++stamp == Int.MAX_VALUE) {
            // A clipper kept by a thread for its life: restart the stamps before they wrap
            remapStamp.fill(0); capStamp.fill(0); outStamp.fill(0)
            stamp = 1
        }
        cuts.clear()
        touched.clear()
        var changed = false
        var prev = -1
        var t = head
        while (t >= 0) {
            val next = nextTri[t]
            val base = t * 3
            val tp = triPos.data
            val i0 = tp[base]; val i1 = tp[base + 1]; val i2 = tp[base + 2]
            val in0 = d[i0] <= 0.0
            val in1 = d[i1] <= 0.0
            val in2 = d[i2] <= 0.0
            if (in0 && in1 && in2) {
                // Kept whole; with two points on the plane it may border the cap
                if ((if (d[i0] == 0.0) 1 else 0) + (if (d[i1] == 0.0) 1 else 0) + (if (d[i2] == 0.0) 1 else 0) >= 2) touched.add(t)
                prev = t
                t = next
                continue
            }
            changed = true
            if (!in0 && !in1 && !in2) {
                unlink(prev, t, next)
                t = next
                continue
            }
            // Sutherland-Hodgman over the triangle's corners
            val tc = triCorner.data
            var n = 0
            for (k in 0 until 3) {
                val cur = tp[base + k]
                val nxt = tp[base + (k + 1) % 3]
                val curIn = d[cur] <= 0.0
                val nextIn = d[nxt] <= 0.0
                if (curIn && (n == 0 || polyPos[n - 1] != cur)) {
                    polyPos[n] = cur
                    polyCorner[n] = tc[base + k]
                    n++
                }
                if (curIn != nextIn) {
                    val s = d[cur] / (d[cur] - d[nxt])
                    val q = if (curIn) cut(cur, nxt) else cut(nxt, cur)
                    if (n == 0 || polyPos[n - 1] != q) {
                        polyPos[n] = q
                        polyCorner[n] = blend(tc[base + k], tc[base + (k + 1) % 3], s)
                        n++
                    }
                }
            }
            if (n > 1 && polyPos[n - 1] == polyPos[0]) n--
            // The fan's pieces: the first takes this slot, a second goes in a new slot right after it
            val material = triMat[t]
            var last = -1
            if (n >= 3) {
                for (k in 1 until n - 1) {
                    val a = polyPos[0]; val b = polyPos[k]; val q = polyPos[k + 1]
                    if (a == b || b == q || a == q) continue
                    val slot = if (last < 0) t else newSlot(material)
                    setTriangle(slot, a, b, q, polyCorner[0], polyCorner[k], polyCorner[k + 1])
                    if (last >= 0) {
                        nextTri.data[last] = slot
                        live++
                    }
                    touched.add(slot)
                    last = slot
                }
            }
            if (last < 0) {
                unlink(prev, t, next)
            } else {
                nextTri.data[last] = next
                if (t == tail) tail = last
                prev = last
            }
            t = next
        }
        if (!changed) return Outcome.UNCHANGED
        if (live == 0) return Outcome.EMPTY
        cap(nx, ny, nz, capMaterial)
        if (deadCount * 2 > posCount) compact()
        return Outcome.CUT
    }

    /** The cell as a mesh, points numbered in first-use order; valid until the next [result]. */
    fun result(): WorkMesh {
        val out = output
        out.clear()
        if (remap.size < posCount) {
            val size = maxOf(posCount, remap.size * 2)
            remap = IntArray(size); remapStamp = IntArray(size)
        }
        if (++stamp == Int.MAX_VALUE) {
            remapStamp.fill(0); capStamp.fill(0); outStamp.fill(0)
            stamp = 1
        }
        val p = pos.data
        var t = head
        while (t >= 0) {
            for (k in 0 until 3) {
                val i = triPos[t * 3 + k]
                if (remapStamp[i] != stamp) {
                    remapStamp[i] = stamp
                    remap[i] = out.addPos(p[i * 3], p[i * 3 + 1], p[i * 3 + 2])
                }
                out.tris.add(remap[i])
                out.corners.add(triCorner[t * 3 + k])
            }
            out.mats.add(triMat[t])
            t = nextTri[t]
        }
        return out
    }

    /**
     * The cell welded as it is numbered: each point, at first use, is rounded to float (the precision pieces are output
     * in, so welding a piece again finds the same points) and merged with an earlier point within [quantum]; triangles
     * that collapse are dropped. The same mesh as welding [result] in a second pass; valid until the next result.
     */
    fun weldedResult(quantum: Double): WorkMesh {
        val out = output
        out.clear()
        if (remap.size < posCount) {
            val size = maxOf(posCount, remap.size * 2)
            remap = IntArray(size); remapStamp = IntArray(size)
        }
        if (++stamp == Int.MAX_VALUE) {
            remapStamp.fill(0); capStamp.fill(0); outStamp.fill(0)
            stamp = 1
        }
        weldMap.reset(posCount)
        val p = pos.data
        val tp = triPos.data
        val tc = triCorner.data
        var t = head
        while (t >= 0) {
            val base = t * 3
            for (k in 0 until 3) {
                val i = tp[base + k]
                if (remapStamp[i] != stamp) {
                    remapStamp[i] = stamp
                    val fx = p[i * 3].toFloat(); val fy = p[i * 3 + 1].toFloat(); val fz = p[i * 3 + 2].toFloat()
                    val existing = weldMap.getOrPut(Math.round(fx / quantum), Math.round(fy / quantum), Math.round(fz / quantum), out.posCount)
                    remap[i] = if (existing >= 0) existing else out.addPos(fx.toDouble(), fy.toDouble(), fz.toDouble())
                }
            }
            val a = remap[tp[base]]; val b = remap[tp[base + 1]]; val c = remap[tp[base + 2]]
            if (a != b && b != c && a != c) {
                out.tris.add(a, b, c)
                out.corners.add(tc[base], tc[base + 1], tc[base + 2])
                out.mats.add(triMat[t])
            }
            t = nextTri[t]
        }
        return out
    }

    /** One clip of [mesh]: [mesh] itself when nothing is cut away, null when nothing is left, else the clipped copy. */
    fun clip(mesh: WorkMesh, nx: Double, ny: Double, nz: Double, c: Double, eps: Double, capMaterial: Int): WorkMesh? {
        begin(mesh)
        return when (clip(nx, ny, nz, c, eps, capMaterial)) {
            Outcome.UNCHANGED -> mesh
            Outcome.EMPTY -> null
            Outcome.CUT -> result()
        }
    }

    /**
     * Drops the dead points and lays the triangles out in surface order. Point ids never reach the output ([result]
     * numbers points by first use), so renumbering them changes nothing but the work later clips do.
     */
    private fun compact() {
        val count = posCount
        if (newId.size < count) newId = IntArray(maxOf(count, newId.size * 2))
        val p = pos.data
        var n = 0
        for (i in 0 until count) {
            if (dead[i]) continue
            newId[i] = n
            p[n * 3] = p[i * 3]; p[n * 3 + 1] = p[i * 3 + 1]; p[n * 3 + 2] = p[i * 3 + 2]
            n++
        }
        pos.truncate(n * 3)
        dead.fill(false, 0, n)
        deadCount = 0
        spareTriPos.clear(); spareTriCorner.clear(); spareTriMat.clear(); spareNextTri.clear()
        var t = head
        var slot = 0
        while (t >= 0) {
            spareTriPos.add(newId[triPos[t * 3]], newId[triPos[t * 3 + 1]], newId[triPos[t * 3 + 2]])
            spareTriCorner.add(triCorner[t * 3], triCorner[t * 3 + 1], triCorner[t * 3 + 2])
            spareTriMat.add(triMat[t])
            t = nextTri[t]
            spareNextTri.add(if (t >= 0) slot + 1 else -1)
            slot++
        }
        var swap = triPos; triPos = spareTriPos; spareTriPos = swap
        swap = triCorner; triCorner = spareTriCorner; spareTriCorner = swap
        swap = triMat; triMat = spareTriMat; spareTriMat = swap
        swap = nextTri; nextTri = spareNextTri; spareNextTri = swap
        head = if (slot > 0) 0 else -1
        tail = slot - 1
    }

    private fun unlink(prev: Int, t: Int, next: Int) {
        if (prev < 0) head = next else nextTri.data[prev] = next
        if (t == tail) tail = prev
        live--
    }

    private fun newSlot(material: Int): Int {
        val slot = triMat.size
        triPos.add(0, 0, 0)
        triCorner.add(0, 0, 0)
        triMat.add(material)
        nextTri.add(-1)
        return slot
    }

    private fun setTriangle(slot: Int, a: Int, b: Int, c: Int, ca: Int, cb: Int, cc: Int) {
        val tp = triPos.data
        tp[slot * 3] = a; tp[slot * 3 + 1] = b; tp[slot * 3 + 2] = c
        val tc = triCorner.data
        tc[slot * 3] = ca; tc[slot * 3 + 1] = cb; tc[slot * 3 + 2] = cc
    }

    /** Room for per-point flags up to [count] points. */
    private fun ensurePoints(count: Int) {
        if (onPlane.size < count) onPlane = onPlane.copyOf(maxOf(count, onPlane.size * 2))
        if (dead.size < count) dead = dead.copyOf(maxOf(count, dead.size * 2))
    }

    /** The point where edge [inside]–[outside] crosses the plane, shared by both triangles of the edge. */
    private fun cut(inside: Int, outside: Int): Int {
        if (d[inside] == 0.0) return inside
        val id = posCount
        val existing = cuts.putIfAbsent(edgeKey(minOf(inside, outside), maxOf(inside, outside)), id)
        if (existing >= 0) return existing
        val t = d[inside] / (d[inside] - d[outside])
        val p = pos.data
        val x = p[inside * 3] + (p[outside * 3] - p[inside * 3]) * t
        val y = p[inside * 3 + 1] + (p[outside * 3 + 1] - p[inside * 3 + 1]) * t
        val z = p[inside * 3 + 2] + (p[outside * 3 + 2] - p[inside * 3 + 2]) * t
        pos.add(x, y, z)
        ensurePoints(id + 1)
        onPlane[id] = true
        dead[id] = false
        return id
    }

    /** Closes the cell's open edges (all on the cut plane) with triangles facing `+n`, appended last. */
    private fun cap(nx: Double, ny: Double, nz: Double, capMaterial: Int) {
        candidates.clear()
        directed.clear()
        // Only triangles with two points on the plane can have an edge on it; in surface order
        val tp = triPos.data
        for (u in 0 until touched.size) {
            val base = touched[u] * 3
            for (k in 0 until 3) {
                val a = tp[base + k]
                val b = tp[base + (k + 1) % 3]
                if (onPlane[a] && onPlane[b]) {
                    directed.put(edgeKey(a, b), 0)
                    candidates.add(a); candidates.add(b)
                }
            }
        }
        // The cap runs each open edge the other way
        from.clear()
        to.clear()
        for (e in 0 until candidates.size step 2) {
            val a = candidates[e]
            val b = candidates[e + 1]
            if (directed.get(edgeKey(b, a)) < 0) { from.add(b); to.add(a) }
        }
        if (from.size == 0) return
        val loops = chain(posCount)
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
        if (px.size < posCount) {
            val size = maxOf(posCount, px.size * 2)
            px = DoubleArray(size); py = DoubleArray(size); capCorner = IntArray(size); capStamp = IntArray(size)
        }
        // Only loop points are read by the triangulator
        val p = pos.data
        for (loop in loops) for (q in loop) {
            px[q] = p[q * 3] * ux + p[q * 3 + 1] * uy + p[q * 3 + 2] * uz
            py[q] = p[q * 3] * vx + p[q * 3 + 1] * vy + p[q * 3 + 2] * vz
        }
        val triangles = CapTriangulator.triangulate(loops, px, py)
        // One cap corner per point: the plane's normal and planar UVs
        for (i in triangles.indices step 3) {
            val slot = newSlot(capMaterial)
            for (k in 0 until 3) {
                val q = triangles[i + k]
                if (capStamp[q] != stamp) {
                    capStamp[q] = stamp
                    capCorner[q] = addCorner(nx, ny, nz, px[q], py[q])
                }
            }
            setTriangle(
                slot, triangles[i], triangles[i + 1], triangles[i + 2],
                capCorner[triangles[i]], capCorner[triangles[i + 1]], capCorner[triangles[i + 2]],
            )
            if (tail < 0) head = slot else nextTri.data[tail] = slot
            tail = slot
            live++
        }
    }

    /** Chains the cap edges ([from] → [to]) into closed loops, in edge order; an edge that does not close a loop is dropped. */
    private fun chain(posCount: Int): List<IntArray> {
        val edges = from.size
        if (firstOut.size < posCount) {
            val size = maxOf(posCount, firstOut.size * 2)
            firstOut = IntArray(size); lastOut = IntArray(size); outStamp = IntArray(size)
        }
        if (nextOut.size < edges) {
            val size = maxOf(edges, nextOut.size * 2)
            nextOut = IntArray(size); used = BooleanArray(size)
        }
        // Each point's outgoing edges, in edge order
        for (e in 0 until edges) {
            val f = from[e]
            nextOut[e] = -1
            used[e] = false
            if (outStamp[f] != stamp) {
                outStamp[f] = stamp
                firstOut[f] = e
            } else {
                nextOut[lastOut[f]] = e
            }
            lastOut[f] = e
        }
        val loops = ArrayList<IntArray>()
        for (start in 0 until edges) {
            if (used[start]) continue
            used[start] = true
            val loop = IntList()
            loop.add(from[start])
            var cur = to[start]
            var closed = false
            var guard = edges
            while (guard-- > 0) {
                if (cur == from[start]) { closed = true; break }
                loop.add(cur)
                if (outStamp[cur] != stamp) break
                var next = firstOut[cur]
                while (next >= 0 && used[next]) next = nextOut[next]
                if (next < 0) break
                used[next] = true
                cur = to[next]
            }
            if (closed && loop.size >= 3) loops += loop.toArray()
        }
        return loops
    }

    private fun addCorner(nx: Double, ny: Double, nz: Double, u: Double, v: Double): Int {
        pool.add(nx, ny, nz, u, v)
        return pool.size / WorkMesh.ATTRS - 1
    }

    /** A new corner [s] of the way from corner [a] to [b], its normal normalized. */
    private fun blend(a: Int, b: Int, s: Double): Int {
        val q = pool.data
        val ia = a * WorkMesh.ATTRS
        val ib = b * WorkMesh.ATTRS
        val nx = q[ia] + (q[ib] - q[ia]) * s
        val ny = q[ia + 1] + (q[ib + 1] - q[ia + 1]) * s
        val nz = q[ia + 2] + (q[ib + 2] - q[ia + 2]) * s
        val l = sqrt(nx * nx + ny * ny + nz * nz)
        val k = if (l > 0.0) 1.0 / l else 1.0
        return addCorner(nx * k, ny * k, nz * k, q[ia + 3] + (q[ib + 3] - q[ia + 3]) * s, q[ia + 4] + (q[ib + 4] - q[ia + 4]) * s)
    }
}
