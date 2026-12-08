package com.pafoid.skate.engine.physics3d.fracture

import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Runtime fracture (PHY-29 §6.4.2, slice 29l): cuts a closed mesh into Voronoi cells around sites placed near the
 * impact point, caps every cut, splits cells that fall apart (concave input) and describes each piece: its mesh,
 * centroid, volume and a convex hull of at most [MAX_HULL_POINTS] points for its collider.
 *
 * Pure and deterministic (§6.4.4): plain double math (`+ − × ÷ sqrt`) in a fixed order, its own random generator, no
 * iteration over hashed collections. The same mesh, seed and impact point give byte-identical pieces. Safe to run on
 * a worker thread: it only reads its [Request].
 */
object RuntimeFracture {
    /** Bigger meshes don't fracture at runtime (§6.4.1). */
    const val MAX_INPUT_TRIANGLES = 4096

    /** Most sites one fracture places (the editor generator's limit, §6.2). */
    const val MAX_SITES = 32

    const val MAX_HULL_POINTS = 32

    /** Pieces under this share of the prop's volume are dropped as dust (§6.4.2 step 4). */
    const val DUST_VOLUME_SHARE = 0.005

    private const val NEAR_RADIUS_SHARE = 0.35
    private const val MIN_SPACING_SHARE = 0.15
    private const val SITE_TRIES = 32
    private const val WELD = 1e-5
    private const val EPSILON_SHARE = 1e-7
    private const val IMPACT_QUANTUM = 1000.0

    /**
     * Working memory kept per worker thread between fractures (PHY-50): the corner pool and the clipper's buffers grow
     * to the largest fracture the thread has run (a few MB) instead of being allocated for every fracture. Everything
     * is cleared or overwritten before use, so a result never depends on an earlier fracture.
     */
    private class Scratch {
        val pool = DoubleList(1 shl 17)
        val clipper = MeshClipper(pool)
    }

    private val scratch = ThreadLocal.withInitial { Scratch() }

    class Request(
        val mesh: FractureMesh,
        /** Impact point in the prop's frame; quantized to 1 mm here. */
        val impactPoint: Vector3f,
        /** Number of sites, clamped to 2..[MAX_SITES]; concave meshes can give more pieces, small cells fewer. */
        val pieces: Int,
        val seed: Long,
        /** Material slot of the cut faces; negative uses the first triangle's. */
        val interiorMaterial: Int = -1,
        /**
         * An extra site whose cell becomes the base piece (§6.4.5, placed by the caller at the raised anchor point);
         * it counts as one of [pieces].
         */
        val anchor: Vector3f? = null,
    )

    class Piece(
        val mesh: FractureMesh,
        val center: Vector3f,
        /** Cubic metres. */
        val volume: Float,
        val hull: List<Vector3f>,
        /** The anchor site's (largest) piece: it stays as the prop's remains. */
        val isBase: Boolean,
    )

    enum class Rejection { EMPTY, TOO_MANY_TRIANGLES, NOT_WATERTIGHT }

    sealed class Result {
        class Pieces(
            val pieces: List<Piece>,
            /** Volume dropped as dust (tiny pieces, and any piece that came out invalid), for the effect. */
            val dustVolume: Float,
            val dustPieces: Int,
            /** The input mesh's volume. */
            val totalVolume: Float,
        ) : Result()

        class Rejected(val reason: Rejection) : Result()
    }

    fun fracture(request: Request): Result {
        val input = request.mesh
        if (input.triangleCount == 0) return Result.Rejected(Rejection.EMPTY)
        if (input.triangleCount > MAX_INPUT_TRIANGLES) return Result.Rejected(Rejection.TOO_MANY_TRIANGLES)
        val scratch = scratch.get()
        scratch.pool.clear()
        val mesh = weld(input, scratch.pool) ?: return Result.Rejected(Rejection.NOT_WATERTIGHT)
        if (!mesh.isClosed()) return Result.Rejected(Rejection.NOT_WATERTIGHT)
        val total = mesh.volumeAndCentroid()[0]
        if (total <= 0.0) return Result.Rejected(Rejection.NOT_WATERTIGHT)

        val min = DoubleArray(3) { Double.MAX_VALUE }
        val max = DoubleArray(3) { -Double.MAX_VALUE }
        for (i in 0 until mesh.posCount) {
            for (k in 0 until 3) {
                val v = mesh.pos[i * 3 + k]
                if (v < min[k]) min[k] = v
                if (v > max[k]) max[k] = v
            }
        }
        val diagonal = sqrt(sq(max[0] - min[0]) + sq(max[1] - min[1]) + sq(max[2] - min[2]))
        // At least twice the weld distance, so no cut point lands within welding distance of a vertex
        val eps = maxOf(diagonal * EPSILON_SHARE, 2.0 * WELD)
        val capMaterial = if (request.interiorMaterial >= 0) request.interiorMaterial else mesh.mats[0]
        val sites = sites(request, min, max, diagonal)

        val clipper = scratch.clipper
        // Each cell's corners are only read until its pieces are built: the pool goes back to the input's corners
        // before the next cell, so it stays small enough to stay in cache
        val inputCorners = scratch.pool.size
        val pieces = ArrayList<Piece>()
        var dust = 0.0
        var dustCount = 0
        val dustLimit = total * DUST_VOLUME_SHARE
        val siteCount = sites.size / 3
        val dist = DoubleArray(siteCount)
        for (i in 0 until siteCount) {
            val sx = sites[i * 3]; val sy = sites[i * 3 + 1]; val sz = sites[i * 3 + 2]
            for (j in 0 until siteCount) dist[j] = sqrt(sq(sites[j * 3] - sx) + sq(sites[j * 3 + 1] - sy) + sq(sites[j * 3 + 2] - sz)) / 2.0
            // Bisecting planes nearest first; ties keep site order
            val order = (0 until siteCount).filter { it != i && dist[it] > 0.0 }.sortedWith(compareBy({ dist[it] }, { it }))
            val planes = DoubleArray(order.size * 4)
            for ((k, j) in order.withIndex()) {
                val len = dist[j] * 2.0
                val nx = (sites[j * 3] - sx) / len
                val ny = (sites[j * 3 + 1] - sy) / len
                val nz = (sites[j * 3 + 2] - sz) / len
                planes[k * 4] = nx; planes[k * 4 + 1] = ny; planes[k * 4 + 2] = nz
                planes[k * 4 + 3] = nx * (sx + sites[j * 3]) / 2.0 + ny * (sy + sites[j * 3 + 1]) / 2.0 + nz * (sz + sites[j * 3 + 2]) / 2.0
            }
            val drop = cull(mesh, planes, order.size, eps) ?: continue
            scratch.pool.truncate(inputCorners)
            clipper.begin(mesh, drop)
            var radius = clipper.radiusAround(sx, sy, sz)
            var empty = false
            for ((k, j) in order.withIndex()) {
                if (dist[j] > radius) break
                when (clipper.clip(planes[k * 4], planes[k * 4 + 1], planes[k * 4 + 2], planes[k * 4 + 3], eps, capMaterial)) {
                    MeshClipper.Outcome.CUT -> radius = clipper.radiusAround(sx, sy, sz)
                    MeshClipper.Outcome.EMPTY -> { empty = true; break }
                    MeshClipper.Outcome.UNCHANGED -> {}
                }
            }
            if (empty) continue
            val weldedIslands = clipper.weldedResult(WELD).islands()
            val isAnchorCell = request.anchor != null && i == 0
            val islandProps = weldedIslands.map { if (it.isClosed()) it.volumeAndCentroid() else null }
            // The anchor cell's largest piece is the remains (§6.4.5): kept even under the dust share, or a break
            // with a support could leave nothing behind (PHY-59: a site next to the anchor makes its cell a sliver)
            val kept = if (!isAnchorCell) -1 else islandProps.indices
                .filter { islandProps[it].let { p -> p != null && p[0] > 0.0 } }
                .maxByOrNull { islandProps[it]!![0] } ?: -1
            var baseIndex = -1
            var baseVolume = 0.0
            for ((k, island) in weldedIslands.withIndex()) {
                val props = islandProps[k]
                if (props == null || (props[0] < dustLimit && k != kept)) {
                    dust += abs(props?.get(0) ?: 0.0)
                    dustCount++
                    continue
                }
                if (isAnchorCell && props[0] > baseVolume) { baseVolume = props[0]; baseIndex = pieces.size }
                pieces += Piece(
                    toFractureMesh(island),
                    Vector3f(props[1].toFloat(), props[2].toFloat(), props[3].toFloat()),
                    props[0].toFloat(),
                    hull(island),
                    isBase = false,
                )
            }
            if (baseIndex >= 0) {
                val p = pieces[baseIndex]
                pieces[baseIndex] = Piece(p.mesh, p.center, p.volume, p.hull, isBase = true)
            }
        }
        return Result.Pieces(pieces, dust.toFloat(), dustCount, total.toFloat())
    }

    /** True when [mesh], welded by position, is a closed and consistently wound surface (what runtime fracture accepts). */
    fun isWatertight(mesh: FractureMesh): Boolean = mesh.triangleCount > 0 && weld(mesh, DoubleList())?.isClosed() == true

    /** Why [mesh] is not watertight, or null when it is (diagnostics). */
    internal fun watertightProblem(mesh: FractureMesh): String? {
        val welded = weld(mesh, DoubleList()) ?: return "a triangle repeats a welded point"
        val edges = HashMap<Long, Int>()
        for (t in 0 until welded.triCount) for (k in 0 until 3) {
            val key = edgeKey(welded.tris[t * 3 + k], welded.tris[t * 3 + (k + 1) % 3])
            edges[key] = (edges[key] ?: 0) + 1
        }
        val doubled = edges.count { it.value > 1 }
        val open = edges.keys.count { key -> !edges.containsKey(edgeKey((key and 0xffffffffL).toInt(), (key ushr 32).toInt())) }
        return if (doubled == 0 && open == 0) null else "$doubled repeated directed edges, $open open edges, ${welded.triCount} triangles"
    }

    /** The input with positions welded (seams keep their normals and UVs per corner); null when a triangle repeats a point. */
    private fun weld(input: FractureMesh, pool: DoubleList): WorkMesh? {
        val mesh = WorkMesh(pool, input.triangleCount)
        val ids = PosMap(input.vertexCount)
        val vertexToPos = IntArray(input.vertexCount)
        val p = input.positions
        for (v in 0 until input.vertexCount) {
            val existing = ids.getOrPut(Math.round(p[v * 3] / WELD), Math.round(p[v * 3 + 1] / WELD), Math.round(p[v * 3 + 2] / WELD), mesh.posCount)
            vertexToPos[v] = if (existing >= 0) existing else mesh.addPos(p[v * 3].toDouble(), p[v * 3 + 1].toDouble(), p[v * 3 + 2].toDouble())
        }
        for (t in 0 until input.triangleCount) {
            val a = vertexToPos[input.indices[t * 3]]
            val b = vertexToPos[input.indices[t * 3 + 1]]
            val c = vertexToPos[input.indices[t * 3 + 2]]
            if (a == b || b == c || a == c) return null
            mesh.tris.add(a); mesh.tris.add(b); mesh.tris.add(c)
            for (k in 0 until 3) {
                val v = input.indices[t * 3 + k]
                mesh.corners.add(
                    mesh.addCorner(
                        input.normals[v * 3].toDouble(), input.normals[v * 3 + 1].toDouble(), input.normals[v * 3 + 2].toDouble(),
                        input.uvs[v * 2].toDouble(), input.uvs[v * 2 + 1].toDouble(),
                    ),
                )
            }
            mesh.mats.add(input.materials[t])
        }
        return mesh
    }

    /**
     * Sites (§6.4.2 step 1): the anchor first when given, then half near the impact point (within 35 % of the
     * diagonal) and half anywhere in the bounds, kept apart by 15 % of `diagonal / N^(1/3)`. A site that finds no
     * room in [SITE_TRIES] tries is left out.
     */
    private fun sites(request: Request, min: DoubleArray, max: DoubleArray, diagonal: Double): DoubleArray {
        val count = request.pieces.coerceIn(2, MAX_SITES)
        val rng = SplitMix64(request.seed)
        val impact = DoubleArray(3)
        val ip = request.impactPoint
        impact[0] = quantize(ip.x); impact[1] = quantize(ip.y); impact[2] = quantize(ip.z)
        val spacing = MIN_SPACING_SHARE * diagonal / cubeRoot(count.toDouble())
        val sites = DoubleList(count * 3)
        request.anchor?.let { a -> sites.add(a.x.toDouble()); sites.add(a.y.toDouble()); sites.add(a.z.toDouble()) }
        val random = count - sites.size / 3
        val near = (random + 1) / 2
        val candidate = DoubleArray(3)
        for (k in 0 until random) {
            for (attempt in 0 until SITE_TRIES) {
                if (k < near) {
                    rng.inUnitBall(candidate)
                    for (a in 0 until 3) candidate[a] = (impact[a] + candidate[a] * NEAR_RADIUS_SHARE * diagonal).coerceIn(min[a], max[a])
                } else {
                    for (a in 0 until 3) candidate[a] = min[a] + (max[a] - min[a]) * rng.nextDouble()
                }
                var free = true
                for (s in 0 until sites.size / 3) {
                    if (sq(sites[s * 3] - candidate[0]) + sq(sites[s * 3 + 1] - candidate[1]) + sq(sites[s * 3 + 2] - candidate[2]) < spacing * spacing) {
                        free = false
                        break
                    }
                }
                if (free) {
                    sites.add(candidate[0]); sites.add(candidate[1]); sites.add(candidate[2])
                    break
                }
            }
        }
        return sites.data.copyOf(sites.size)
    }

    /**
     * The triangles of [mesh] the cell's clips would only drop whole: strictly inside every plane before one it is
     * strictly outside of. Such a triangle is never cut and never borders a cap, so dropping it first leaves every clip's
     * result the same (the speed pass, PHY-50). True per dropped triangle; null when every triangle is dropped.
     */
    private fun cull(mesh: WorkMesh, planes: DoubleArray, planeCount: Int, eps: Double): BooleanArray? {
        val posCount = mesh.posCount
        val pos = mesh.pos.data
        // Per point: the first plane it is not strictly inside, as plane * 2 + 1 when strictly outside it
        // (planeCount * 2 when inside them all)
        val stop = IntArray(posCount)
        for (i in 0 until posCount) {
            val x = pos[i * 3]; val y = pos[i * 3 + 1]; val z = pos[i * 3 + 2]
            var code = planeCount * 2
            for (k in 0 until planeCount) {
                var v = planes[k * 4] * x + planes[k * 4 + 1] * y + planes[k * 4 + 2] * z - planes[k * 4 + 3]
                if (abs(v) <= eps) v = 0.0
                if (v < 0.0) continue
                code = if (v > 0.0) k * 2 + 1 else k * 2
                break
            }
            stop[i] = code
        }
        // A triangle is dropped when its three points stop at the same plane, all strictly outside it
        val triCount = mesh.triCount
        val tris = mesh.tris.data
        val dropTri = BooleanArray(triCount)
        var dropped = 0
        for (t in 0 until triCount) {
            val a = stop[tris[t * 3]]
            if (a and 1 == 1 && a == stop[tris[t * 3 + 1]] && a == stop[tris[t * 3 + 2]]) { dropTri[t] = true; dropped++ }
        }
        return if (dropped == triCount) null else dropTri
    }

    /**
     * Hull points (§6.4.2 step 5): the extreme points along the 26 axis and diagonal directions, then the points
     * farthest from those picked so far, up to [MAX_HULL_POINTS]. All picks are on or near the hull; the collider is
     * their convex hull.
     */
    private fun hull(mesh: WorkMesh): List<Vector3f> {
        val n = mesh.posCount
        val picked = BooleanArray(n)
        val order = IntList()
        // The extreme point along each direction, all directions in one pass (ties keep the first point)
        val best = IntArray(26)
        val bestDot = DoubleArray(26) { -Double.MAX_VALUE }
        for (i in 0 until n) {
            val x = mesh.x(i); val y = mesh.y(i); val z = mesh.z(i)
            var dir = 0
            for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
                if (dx == 0 && dy == 0 && dz == 0) continue
                val d = dx * x + dy * y + dz * z
                if (d > bestDot[dir]) { bestDot[dir] = d; best[dir] = i }
                dir++
            }
        }
        for (dir in 0 until 26) {
            if (!picked[best[dir]] && order.size < MAX_HULL_POINTS) { picked[best[dir]] = true; order.add(best[dir]) }
        }
        val nearest = DoubleArray(n) { Double.MAX_VALUE }
        for (k in 0 until order.size - 1) updateNearest(mesh, order[k], nearest, null)
        // Each update also finds the farthest point not picked yet (ties keep the first)
        var farthest = updateNearest(mesh, order[order.size - 1], nearest, picked)
        while (order.size < MAX_HULL_POINTS && farthest >= 0) {
            picked[farthest] = true
            order.add(farthest)
            farthest = updateNearest(mesh, farthest, nearest, picked)
        }
        return List(order.size) { k -> val i = order[k]; Vector3f(mesh.x(i).toFloat(), mesh.y(i).toFloat(), mesh.z(i).toFloat()) }
    }

    /** Lowers each point's distance to the picks with [p]; returns the farthest point not in [picked], or -1. */
    private fun updateNearest(mesh: WorkMesh, p: Int, nearest: DoubleArray, picked: BooleanArray?): Int {
        val pos = mesh.pos.data
        val px = pos[p * 3]; val py = pos[p * 3 + 1]; val pz = pos[p * 3 + 2]
        var best = -1
        var bestD = 0.0
        for (i in 0 until mesh.posCount) {
            val d = sq(pos[i * 3] - px) + sq(pos[i * 3 + 1] - py) + sq(pos[i * 3 + 2] - pz)
            if (d < nearest[i]) nearest[i] = d
            if (picked != null && !picked[i] && nearest[i] > bestD) { bestD = nearest[i]; best = i }
        }
        return best
    }

    /** One output vertex per distinct (position, normal, UV) corner, in first-use order. */
    private fun toFractureMesh(mesh: WorkMesh): FractureMesh {
        val corners = mesh.triCount * 3
        val indices = IntArray(corners)
        // Each output vertex's position and corner; a position's vertices are chained, and a corner matches one when
        // its attributes are equal as floats
        val vertexPos = IntList(corners)
        val vertexCorner = IntList(corners)
        val nextVertex = IntList(corners)
        val firstVertex = IntArray(mesh.posCount) { -1 }
        val key = IntArray(WorkMesh.ATTRS)
        for (i in 0 until corners) {
            val p = mesh.tris[i]
            val a = mesh.corners[i]
            for (n in 0 until WorkMesh.ATTRS) key[n] = mesh.attr(a, n).toFloat().toRawBits()
            var id = firstVertex[p]
            var last = -1
            while (id >= 0) {
                val other = vertexCorner[id]
                var equal = true
                for (n in 0 until WorkMesh.ATTRS) if (mesh.attr(other, n).toFloat().toRawBits() != key[n]) { equal = false; break }
                if (equal) break
                last = id
                id = nextVertex[id]
            }
            if (id < 0) {
                id = vertexPos.size
                vertexPos.add(p); vertexCorner.add(a); nextVertex.add(-1)
                if (last < 0) firstVertex[p] = id else nextVertex.data[last] = id
            }
            indices[i] = id
        }
        val count = vertexPos.size
        val positions = FloatArray(count * 3)
        val normals = FloatArray(count * 3)
        val uvs = FloatArray(count * 2)
        for (v in 0 until count) {
            val p = vertexPos[v]
            val a = vertexCorner[v]
            positions[v * 3] = mesh.x(p).toFloat(); positions[v * 3 + 1] = mesh.y(p).toFloat(); positions[v * 3 + 2] = mesh.z(p).toFloat()
            normals[v * 3] = mesh.attr(a, 0).toFloat(); normals[v * 3 + 1] = mesh.attr(a, 1).toFloat(); normals[v * 3 + 2] = mesh.attr(a, 2).toFloat()
            uvs[v * 2] = mesh.attr(a, 3).toFloat(); uvs[v * 2 + 1] = mesh.attr(a, 4).toFloat()
        }
        return FractureMesh(positions, normals, uvs, indices, mesh.mats.toArray())
    }

    private fun quantize(v: Float): Double = (v * IMPACT_QUANTUM).roundToLong() / IMPACT_QUANTUM

    /** N^(1/3) by Newton's method (only + − × ÷, so the result is the same everywhere). */
    private fun cubeRoot(a: Double): Double {
        var x = if (a > 1.0) a / 3.0 else 1.0
        repeat(40) { x = (2.0 * x + a / (x * x)) / 3.0 }
        return x
    }

    private fun sq(v: Double) = v * v
}

/** SplitMix64: a small, fully specified random generator, so sites are the same on every JVM. */
internal class SplitMix64(seed: Long) {
    private var state = seed

    fun next(): Long {
        state += -0x61c8864680b583ebL
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    /** In [0, 1). */
    fun nextDouble(): Double = (next() ushr 11) * (1.0 / (1L shl 53))

    /** A point in the unit ball by rejection (the centre after 64 misses, which never happens in practice). */
    fun inUnitBall(out: DoubleArray) {
        repeat(64) {
            val x = nextDouble() * 2.0 - 1.0
            val y = nextDouble() * 2.0 - 1.0
            val z = nextDouble() * 2.0 - 1.0
            if (x * x + y * y + z * z <= 1.0) { out[0] = x; out[1] = y; out[2] = z; return }
        }
        out[0] = 0.0; out[1] = 0.0; out[2] = 0.0
    }
}
