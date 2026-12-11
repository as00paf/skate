package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import org.joml.Vector3f

object AiFlee {

    /** Floods the walkable floor connected to [position] out to [radius] (m) and takes the cell farthest from [threat]. */
    fun point(grid: NavGrid, position: Vector3f, threat: Vector3f, radius: Float): Vector3f {
        val start = grid.nearestSpan(position, grid.cellSize * 2f)
        if (start < 0) return Vector3f(position)
        val visited = BooleanArray(grid.spanCount)
        val queue = ArrayDeque<Int>()
        visited[start] = true
        queue.addLast(start)
        val at = Vector3f()
        var best = start
        var bestDistance = -1f
        val r2 = radius * radius
        while (queue.isNotEmpty()) {
            val span = queue.removeFirst()
            grid.center(span, at)
            val d = flat2(at, threat)
            if (d > bestDistance) {
                bestDistance = d
                best = span
            }
            for (dz in -1..1) for (dx in -1..1) {
                if (dx == 0 && dz == 0) continue
                val next = grid.neighbor(span, dx, dz)
                if (next < 0 || visited[next]) continue
                visited[next] = true
                if (flat2(grid.center(next, at), position) <= r2) queue.addLast(next)
            }
        }
        return grid.center(best)
    }

    private fun flat2(a: Vector3f, b: Vector3f): Float {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return dx * dx + dz * dz
    }
}
