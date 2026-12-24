package com.pafoid.skate.editor.commands.scene.placement

import org.joml.Vector3f

data class PathPoint(val position: Vector3f, val direction: Vector3f)

object PathSpread {

    fun positions(points: List<Vector3f>, count: Int): List<PathPoint> {
        if (points.size < 2 || count < 1) return emptyList()
        val lengths = points.zipWithNext { a, b -> a.distance(b) }
        val total = lengths.sum()
        return (0 until count).map { i ->
            val target = if (count == 1) 0f else total * i / (count - 1)
            at(points, lengths, target)
        }
    }

    private fun at(points: List<Vector3f>, lengths: List<Float>, distance: Float): PathPoint {
        var left = distance
        var segment = 0
        while (segment < lengths.lastIndex && left > lengths[segment]) {
            left -= lengths[segment]
            segment++
        }
        val a = points[segment]
        val b = points[segment + 1]
        val len = lengths[segment]
        val f = if (len > 0f) (left / len).coerceIn(0f, 1f) else 0f
        val direction = Vector3f(b).sub(a).let { if (len > 0f) it.normalize() else it.zero() }
        return PathPoint(Vector3f(a).lerp(b, f), direction)
    }
}
