package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * One path search on a [NavGrid], advanced a bounded number of node expansions at a time so that many
 * searches share a per-frame budget: A* over the spans (8 neighbours, octile heuristic, climbing costs its height),
 * then string pulling so the path keeps only the corners where the straight walk would leave the floor.
 *
 * The start and the goal snap to the walkable floor within [snapDistance]. With no walkable start the search fails;
 * with an unreachable goal (or none near [to]) it returns the path to the reachable span nearest the goal, PARTIAL.
 */
class NavPathQuery(
    private val grid: NavGrid,
    from: Vector3f,
    to: Vector3f,
    snapDistance: Float = DEFAULT_SNAP_DISTANCE,
) {
    private val fromPoint = Vector3f(from)
    private val toPoint = Vector3f(to)
    private val start = grid.nearestSpan(from, snapDistance)
    private val goal = grid.nearestSpan(to, snapDistance)
    private val target = if (goal >= 0) grid.center(goal) else Vector3f(to)

    private val g = FloatArray(if (start >= 0) grid.spanCount else 0) { Float.POSITIVE_INFINITY }
    private val parent = IntArray(g.size) { -1 }
    private val closed = BooleanArray(g.size)
    private val open = SpanHeap()
    private var closest = start
    private var closestH = Float.POSITIVE_INFINITY
    private val scratch = Vector3f()

    /** Node expansions so far. */
    var expansions: Int = 0
        private set

    /** The search has ended; [result] holds the path. */
    var done: Boolean = false
        private set

    /** The path once [done]; [NO_PATH] before. */
    var result: NavPath = NO_PATH
        private set

    init {
        if (start < 0) {
            done = true
        } else {
            g[start] = 0f
            closestH = heuristic(start)
            open.push(start, closestH)
        }
    }

    /** Expands at most [budget] nodes; returns how many it used (0 once [done]). */
    fun step(budget: Int): Int {
        if (done) return 0
        var used = 0
        while (used < budget) {
            if (open.isEmpty()) {
                finish(closest, NavPathStatus.PARTIAL)
                return used
            }
            val s = open.pop()
            if (closed[s]) continue
            closed[s] = true
            used++
            expansions++
            if (s == goal) {
                finish(s, NavPathStatus.COMPLETE)
                return used
            }
            val h = heuristic(s)
            if (h < closestH) {
                closest = s
                closestH = h
            }
            for (dz in -1..1) for (dx in -1..1) {
                if (dx == 0 && dz == 0) continue
                val n = grid.neighbor(s, dx, dz)
                if (n < 0 || closed[n]) continue
                val flat = if (dx != 0 && dz != 0) DIAGONAL * grid.cellSize else grid.cellSize
                val cost = g[s] + flat + abs(grid.spanHeight(n) - grid.spanHeight(s))
                if (cost < g[n]) {
                    g[n] = cost
                    parent[n] = s
                    open.push(n, cost + heuristic(n))
                }
            }
        }
        return used
    }

    private fun heuristic(span: Int): Float {
        val c = grid.center(span, scratch)
        val dx = abs(c.x - target.x)
        val dz = abs(c.z - target.z)
        return max(dx, dz) + (DIAGONAL - 1f) * min(dx, dz)
    }

    private fun finish(end: Int, status: NavPathStatus) {
        done = true
        val spans = ArrayList<Int>()
        var s = end
        while (s >= 0) {
            spans += s
            s = parent[s]
        }
        spans.reverse()
        val points = spans.mapIndexed { i, span ->
            when {
                i == 0 -> onFloor(span, fromPoint)
                i == spans.lastIndex && status == NavPathStatus.COMPLETE -> onFloor(span, toPoint)
                else -> grid.center(span)
            }
        }
        if (points.size == 1 && status == NavPathStatus.COMPLETE) {
            result = NavPath(listOf(points[0], onFloor(end, toPoint)).distinct(), status)
            return
        }
        result = NavPath(pull(spans, points), status)
    }

    /** [p] on [span]'s floor when [p] is over its cell, else the cell's centre. */
    private fun onFloor(span: Int, p: Vector3f): Vector3f =
        if (grid.cellX(p.x) == grid.spanX(span) && grid.cellZ(p.z) == grid.spanZ(span)) Vector3f(p.x, grid.spanHeight(span), p.z)
        else grid.center(span)

    /** String pulling: keeps a point only where the straight walk from the last kept one to the next would fail. */
    private fun pull(spans: List<Int>, points: List<Vector3f>): List<Vector3f> {
        if (points.size <= 2) return points
        val out = arrayListOf(points[0])
        var anchor = 0
        for (i in 1 until points.lastIndex) {
            val a = points[anchor]
            val b = points[i + 1]
            if (grid.walkLine(spans[anchor], a.x, a.z, b.x, b.z) != spans[i + 1]) {
                out += points[i]
                anchor = i
            }
        }
        out += points.last()
        return out
    }
}

/** How far a path's start and goal may be from the walkable floor (m). */
const val DEFAULT_SNAP_DISTANCE = 2f

private val DIAGONAL = sqrt(2f)
