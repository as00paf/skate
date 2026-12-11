package com.pafoid.skate.engine.gameplay.navigation

import com.pafoid.skate.engine.gameplay.DebugLines
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** Debug lines for navigation: the walkable floor's outline and steps, and each agent's path and avoidance. */
object NavDebugDraw {

    /**
     * The outline of [grid]'s walkable floor within [radius] (m, on X/Z) of [center]: an edge where a walkable cell has
     * no walkable neighbour, and a step mark where it climbs to one. Lines float [LIFT] above the floor.
     */
    fun grid(grid: NavGrid, center: Vector3f, radius: Float, lines: DebugLines) {
        val cells = ceil(radius / grid.cellSize).toInt()
        val cx = grid.cellX(center.x)
        val cz = grid.cellZ(center.z)
        val a = Vector3f()
        val b = Vector3f()
        val c = grid.cellSize
        for (z in cz - cells..cz + cells) for (x in cx - cells..cx + cells) {
            for (s in grid.spans(x, z)) {
                if (!grid.walkable[s]) continue
                val y = grid.spanHeight(s) + LIFT
                val x0 = grid.originX + x * c
                val z0 = grid.originZ + z * c
                for ((dx, dz) in SIDES) {
                    val n = grid.neighbor(s, dx, dz)
                    val color = when {
                        n < 0 -> EDGE
                        abs(grid.spanHeight(n) - grid.spanHeight(s)) > STEP_MARK -> STEP
                        else -> continue
                    }
                    when {
                        dx == 1 -> { a.set(x0 + c, y, z0); b.set(x0 + c, y, z0 + c) }
                        dx == -1 -> { a.set(x0, y, z0); b.set(x0, y, z0 + c) }
                        dz == 1 -> { a.set(x0, y, z0 + c); b.set(x0 + c, y, z0 + c) }
                        else -> { a.set(x0, y, z0); b.set(x0 + c, y, z0) }
                    }
                    lines.line(a, b, color)
                }
            }
        }
    }

    /**
     * An agent at [position]: its body circle of [radius], the path from it through the corners left (from [corner]),
     * the destination ring, and its chosen [velocity] (one second ahead).
     */
    fun agent(position: Vector3f, radius: Float, path: NavPath?, corner: Int, velocity: Vector3f, lines: DebugLines) {
        circle(position, radius, BODY, lines)
        val points = path?.points.orEmpty()
        if (points.isNotEmpty()) {
            var from = Vector3f(position).add(0f, LIFT, 0f)
            for (i in corner.coerceAtLeast(0) until points.size) {
                val to = Vector3f(points[i]).add(0f, LIFT, 0f)
                lines.line(from, to, PATH)
                from = to
            }
            circle(points.last(), DESTINATION_RING, if (path!!.partial) UNREACHABLE else PATH, lines)
        }
        val lifted = Vector3f(position).add(0f, LIFT * 2f, 0f)
        lines.line(lifted, Vector3f(lifted).add(velocity.x, 0f, velocity.z), VELOCITY)
    }

    private fun circle(center: Vector3f, radius: Float, color: Vector3f, lines: DebugLines) {
        val a = Vector3f()
        val b = Vector3f()
        for (i in 0 until CIRCLE_SEGMENTS) {
            val t0 = i * FULL_TURN / CIRCLE_SEGMENTS
            val t1 = (i + 1) * FULL_TURN / CIRCLE_SEGMENTS
            a.set(center.x + cos(t0) * radius, center.y + LIFT, center.z + sin(t0) * radius)
            b.set(center.x + cos(t1) * radius, center.y + LIFT, center.z + sin(t1) * radius)
            lines.line(a, b, color)
        }
    }
}

/** Lines float this far above the floor (m). */
private const val LIFT = 0.04f
private const val STEP_MARK = 0.05f
private const val DESTINATION_RING = 0.3f
private const val CIRCLE_SEGMENTS = 12
private const val FULL_TURN = (2.0 * Math.PI).toFloat()
private val SIDES = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
private val EDGE = Vector3f(0.2f, 0.9f, 0.3f)
private val STEP = Vector3f(0.95f, 0.8f, 0.2f)
private val BODY = Vector3f(1f, 1f, 1f)
private val PATH = Vector3f(0.2f, 0.8f, 1f)
private val UNREACHABLE = Vector3f(1f, 0.3f, 0.2f)
private val VELOCITY = Vector3f(1f, 0.3f, 0.9f)
