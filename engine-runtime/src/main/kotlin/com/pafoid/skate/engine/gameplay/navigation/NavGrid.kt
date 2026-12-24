package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sign

/**
 * Square columns over X/Z, each holding one span per floor (the ground under a platform and its top are two). A
 * diagonal move also needs both cardinal moves around the corner, so paths never cut a wall's corner.
 * [sourceHash] is stale when the level's hash differs.
 */
class NavGrid(
    val originX: Float,
    val originZ: Float,
    val cellSize: Float,
    val sizeX: Int,
    val sizeZ: Int,
    val stepHeight: Float,
    private val columnStart: IntArray,
    private val spanY: FloatArray,
    val walkable: BooleanArray,
    val sourceHash: Long = 0L,
) : NavigationData {

    init {
        require(cellSize > 0f && sizeX > 0 && sizeZ > 0) { "empty grid" }
        require(columnStart.size == sizeX * sizeZ + 1 && columnStart.last() == spanY.size && walkable.size == spanY.size) {
            "column table does not match the spans"
        }
    }

    val spanCount: Int get() = spanY.size

    private val spanColumn = IntArray(spanY.size).also { owner ->
        for (c in 0 until sizeX * sizeZ) for (s in columnStart[c] until columnStart[c + 1]) owner[s] = c
    }

    val walkableCount: Int get() = walkable.count { it }

    fun inside(x: Int, z: Int): Boolean = x in 0 until sizeX && z in 0 until sizeZ

    fun cellX(worldX: Float): Int = floor((worldX - originX) / cellSize).toInt()

    fun cellZ(worldZ: Float): Int = floor((worldZ - originZ) / cellSize).toInt()

    /** Empty outside the grid. */
    fun spans(x: Int, z: Int): IntRange =
        if (!inside(x, z)) IntRange.EMPTY else (x + z * sizeX).let { c -> columnStart[c] until columnStart[c + 1] }

    fun spanX(span: Int): Int = spanColumn[span] % sizeX

    fun spanZ(span: Int): Int = spanColumn[span] / sizeX

    fun spanHeight(span: Int): Float = spanY[span]

    fun center(span: Int, dest: Vector3f = Vector3f()): Vector3f =
        dest.set(originX + (spanX(span) + 0.5f) * cellSize, spanY[span], originZ + (spanZ(span) + 0.5f) * cellSize)

    /** Nearest height within [stepHeight], or -1. */
    fun connected(span: Int, x: Int, z: Int): Int {
        var best = -1
        var bestDy = Float.MAX_VALUE
        val y = spanY[span]
        for (t in spans(x, z)) {
            if (!walkable[t]) continue
            val dy = abs(spanY[t] - y)
            if (dy <= stepHeight && dy < bestDy) {
                best = t
                bestDy = dy
            }
        }
        return best
    }

    /** -1 when blocked; a diagonal needs both cardinal moves. */
    fun neighbor(span: Int, dx: Int, dz: Int): Int {
        val x = spanX(span)
        val z = spanZ(span)
        if (dx == 0 || dz == 0) return connected(span, x + dx, z + dz)
        val a = connected(span, x + dx, z)
        val b = connected(span, x, z + dz)
        if (a < 0 || b < 0) return -1
        val viaA = connected(a, x + dx, z + dz)
        return if (viaA >= 0 && connected(b, x + dx, z + dz) == viaA) viaA else -1
    }

    /** -1 when none. */
    fun spanAt(position: Vector3f): Int {
        var best = -1
        var bestDy = Float.MAX_VALUE
        for (t in spans(cellX(position.x), cellZ(position.z))) {
            if (!walkable[t]) continue
            val dy = abs(spanY[t] - position.y)
            if (dy <= stepHeight && dy < bestDy) {
                best = t
                bestDy = dy
            }
        }
        return best
    }

    /** Measured to cell centres; -1 when none. */
    fun nearestSpan(position: Vector3f, maxDistance: Float): Int {
        spanAt(position).let { if (it >= 0) return it }
        val cx = cellX(position.x)
        val cz = cellZ(position.z)
        val rings = ceil(maxDistance / cellSize).toInt() + 1
        val p = Vector3f()
        var best = -1
        var bestD = maxDistance * maxDistance
        for (r in 0..rings) {
            if (best >= 0 && ((r - 1) * cellSize).let { it * it } > bestD) break
            for (z in cz - r..cz + r) for (x in cx - r..cx + r) {
                if (max(abs(x - cx), abs(z - cz)) != r) continue
                for (t in spans(x, z)) {
                    if (!walkable[t]) continue
                    val d = center(t, p).distanceSquared(position)
                    if (d <= bestD) {
                        best = t
                        bestD = d
                    }
                }
            }
        }
        return best
    }

    /**
     * A corner crossed exactly needs both cardinal steps. -1 when the line leaves walkable ground. When only one axis
     * is left the walk steps that one: stepping the other would overshoot an end on a cell boundary.
     */
    fun walkLine(span: Int, ax: Float, az: Float, bx: Float, bz: Float): Int {
        var s = span
        var x = spanX(s)
        var z = spanZ(s)
        val endX = cellX(bx)
        val endZ = cellZ(bz)
        if (!inside(endX, endZ)) return -1
        val dx = bx - ax
        val dz = bz - az
        val stepX = sign(dx).toInt()
        val stepZ = sign(dz).toInt()
        val tDeltaX = if (stepX != 0) cellSize / abs(dx) else Float.MAX_VALUE
        val tDeltaZ = if (stepZ != 0) cellSize / abs(dz) else Float.MAX_VALUE
        var tMaxX = if (stepX != 0) ((originX + (x + if (stepX > 0) 1 else 0) * cellSize) - ax) / dx else Float.MAX_VALUE
        var tMaxZ = if (stepZ != 0) ((originZ + (z + if (stepZ > 0) 1 else 0) * cellSize) - az) / dz else Float.MAX_VALUE
        var guard = abs(endX - x) + abs(endZ - z) + 2
        while ((x != endX || z != endZ) && guard-- > 0) {
            val diff = when {
                z == endZ -> -1f
                x == endX -> 1f
                else -> tMaxX - tMaxZ
            }
            when {
                diff < -CORNER_EPSILON -> {
                    x += stepX
                    tMaxX += tDeltaX
                    s = connected(s, x, z)
                }
                diff > CORNER_EPSILON -> {
                    z += stepZ
                    tMaxZ += tDeltaZ
                    s = connected(s, x, z)
                }
                else -> {
                    s = neighbor(s, stepX, stepZ)
                    x += stepX
                    z += stepZ
                    tMaxX += tDeltaX
                    tMaxZ += tDeltaZ
                }
            }
            if (s < 0) return -1
        }
        return if (x == endX && z == endZ) s else -1
    }

    override fun findPath(from: Vector3f, to: Vector3f): NavPath = NavPathQuery(this, from, to).run {
        step(Int.MAX_VALUE)
        result
    }

    override fun nearestWalkable(position: Vector3f, maxDistance: Float, dest: Vector3f): Vector3f? {
        val span = nearestSpan(position, maxDistance)
        if (span < 0) return null
        if (spanX(span) == cellX(position.x) && spanZ(span) == cellZ(position.z)) return dest.set(position.x, spanY[span], position.z)
        return center(span, dest)
    }

    override fun raycast(from: Vector3f, to: Vector3f): Boolean {
        val start = spanAt(from)
        if (start < 0) return false
        val end = walkLine(start, from.x, from.z, to.x, to.z)
        return end >= 0 && abs(spanY[end] - to.y) <= stepHeight
    }

    override fun isWalkable(position: Vector3f): Boolean = spanAt(position) >= 0
}

private const val CORNER_EPSILON = 1e-5f
