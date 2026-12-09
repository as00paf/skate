package com.pafoid.skate.engine.gameplay.navigation

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** What a bake covers and the agent it is for; the box [min]..[max] is in world space. */
data class NavBakeSettings(
    val min: Vector3f,
    val max: Vector3f,
    val cellSize: Float = 0.25f,
    val agentRadius: Float = 0.35f,
    val agentHeight: Float = 1.8f,
    /** Steepest walkable floor (degrees). */
    val maxSlope: Float = 45f,
    /** Highest step between neighbouring cells an agent walks up or down (m). */
    val stepHeight: Float = 0.4f,
    /** Layers whose static colliders are floors and obstacles. */
    val layerMask: Int = ALL_LAYERS,
)

/**
 * Bakes a [NavGrid] from the world as [ScenePhysicsQueries] see it, so every physics backend bakes the
 * same. Only colliders [isStatic] accepts count; dynamic bodies and characters are skipped.
 *
 * - **Floors:** one ray down through each column (`raycastAll`); every static hit whose surface is no steeper than
 *   `maxSlope` is a floor candidate.
 * - **Headroom:** no other static surface in the column within `agentHeight` above the floor (a ray down meets the
 *   floor under a low box too), and a thin capsule from a step above the floor up to `agentHeight` touches no static
 *   collider (overhangs beside the column).
 * - **Erosion:** a span closer than `agentRadius` to the edge of the walkable floor (a wall, a drop, the bake's
 *   bounds) is not walkable, so an agent's centre on a walkable span keeps its body off the walls.
 */
object NavBaker {

    fun bake(
        settings: NavBakeSettings,
        queries: ScenePhysicsQueries,
        isStatic: (GameObject?) -> Boolean,
        sourceHash: Long = 0L,
    ): NavGrid = with(settings) {
        require(cellSize > 0f) { "cell size must be positive" }
        val sizeX = max(1, ceil((max.x - min.x) / cellSize).toInt())
        val sizeZ = max(1, ceil((max.z - min.z) / cellSize).toInt())
        val minNormalY = cos(Math.toRadians(maxSlope.toDouble())).toFloat() - SLOPE_EPSILON
        val columnStart = IntArray(sizeX * sizeZ + 1)
        val heights = ArrayList<Float>()
        val top = Vector3f()
        val bottom = Vector3f()
        for (z in 0 until sizeZ) for (x in 0 until sizeX) {
            val c = x + z * sizeX
            columnStart[c] = heights.size
            val cx = min.x + (x + 0.5f) * cellSize
            val cz = min.z + (z + 0.5f) * cellSize
            top.set(cx, max.y + RAY_MARGIN, cz)
            bottom.set(cx, min.y - RAY_MARGIN, cz)
            val hits = queries.raycastAll(top, bottom, layerMask).filter { isStatic(it.gameObject) }
            val surfaces = hits.map { it.point.y }
            val floors = hits.filter { it.normal.y >= minNormalY }.map { it.point.y }.sorted()
            var last = Float.NEGATIVE_INFINITY
            for (y in floors) {
                if (y - last < MERGE_DISTANCE) continue
                last = y
                // A surface above within the agent's height is a solid over (or around) this floor: no room.
                if (surfaces.any { it > y + MERGE_DISTANCE && it < y + agentHeight }) continue
                if (headroom(queries, isStatic, settings, cx, y, cz)) heights += y
            }
        }
        columnStart[sizeX * sizeZ] = heights.size
        val spanY = heights.toFloatArray()
        val candidates = NavGrid(min.x, min.z, cellSize, sizeX, sizeZ, stepHeight, columnStart, spanY, BooleanArray(spanY.size) { true })
        NavGrid(min.x, min.z, cellSize, sizeX, sizeZ, stepHeight, columnStart, spanY, erode(candidates, agentRadius), sourceHash)
    }

    private fun headroom(
        queries: ScenePhysicsQueries,
        isStatic: (GameObject?) -> Boolean,
        s: NavBakeSettings,
        x: Float,
        floor: Float,
        z: Float,
    ): Boolean {
        val radius = min(s.cellSize * HEADROOM_RADIUS_SHARE, s.agentRadius).coerceAtLeast(MIN_RADIUS)
        val low = floor + s.stepHeight + HEADROOM_GAP
        val high = floor + s.agentHeight
        if (high <= low) return true
        val cylinder = (high - low - 2f * radius).coerceAtLeast(0f)
        val centre = Vector3f(x, (low + high) * 0.5f, z)
        return queries.overlap(ColliderShape.Capsule(radius, cylinder.coerceAtLeast(MIN_CYLINDER), 1), centre, Quaternionf(), s.layerMask)
            .none(isStatic)
    }

    /**
     * Walkable flags of [grid]'s spans after erosion: the distance (in cells, 8-connected, diagonals sqrt 2) from each
     * span to the nearest border span, a span missing one of its four cardinal neighbours; a span stays walkable when
     * its centre is at least [radius] from the floor's edge (half a cell beyond the border span's centre).
     */
    internal fun erode(grid: NavGrid, radius: Float): BooleanArray {
        val n = grid.spanCount
        val distance = FloatArray(n) { Float.POSITIVE_INFINITY }
        val heap = SpanHeap()
        for (s in 0 until n) {
            if (CARDINALS.any { (dx, dz) -> grid.neighbor(s, dx, dz) < 0 }) {
                distance[s] = 0f
                heap.push(s, 0f)
            }
        }
        val done = BooleanArray(n)
        while (!heap.isEmpty()) {
            val s = heap.pop()
            if (done[s]) continue
            done[s] = true
            for (dz in -1..1) for (dx in -1..1) {
                if (dx == 0 && dz == 0) continue
                val t = grid.neighbor(s, dx, dz)
                if (t < 0 || done[t]) continue
                val d = distance[s] + if (dx != 0 && dz != 0) DIAGONAL_CELLS else 1f
                if (d < distance[t]) {
                    distance[t] = d
                    heap.push(t, d)
                }
            }
        }
        return BooleanArray(n) { s -> (distance[s] + 0.5f) * grid.cellSize >= radius - SLOPE_EPSILON }
    }
}

private val CARDINALS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
private val DIAGONAL_CELLS = sqrt(2f)

/** Rays start and end this far outside the bake's box (m). */
private const val RAY_MARGIN = 0.05f

/** Floor hits closer than this in one column are one floor (two faces meeting at a seam) (m). */
private const val MERGE_DISTANCE = 0.05f

/** The headroom capsule starts this far above a step's height (m). */
private const val HEADROOM_GAP = 0.05f

/** Share of a cell the headroom capsule's radius covers. */
private const val HEADROOM_RADIUS_SHARE = 0.25f

private const val MIN_RADIUS = 0.01f
private const val MIN_CYLINDER = 1e-3f
private const val SLOPE_EPSILON = 1e-4f
