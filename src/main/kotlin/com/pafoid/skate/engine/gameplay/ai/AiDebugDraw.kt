package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.gameplay.DebugLines
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin

object AiDebugDraw {

    /** Metres: a noise that loud is heard within the drawn circle. */
    const val HEARING_REFERENCE = 10f

    /** [yaw] radians, 0 = +Z. */
    fun ai(
        eye: Vector3f, yaw: Float, tuning: AiProfile, sees: Boolean, target: Vector3f?, lastKnown: Vector3f?,
        route: List<Vector3f>, lines: DebugLines,
    ) {
        cone(eye, yaw, tuning, if (sees) SEEING else SIGHT, lines)
        if (tuning.hearing) circle(Vector3f(eye.x, eye.y - tuning.eyeHeight + LIFT, eye.z), HEARING_REFERENCE * tuning.hearingRange, HEARING, lines)
        if (target != null) lines.line(eye, target, if (sees) SEEING else SIGHT_RAY)
        if (lastKnown != null) cross(lastKnown, LAST_KNOWN, lines)
        route.zipWithNext().forEach { (a, b) -> lines.line(lifted(a), lifted(b), ROUTE) }
        if (route.size > 2) lines.line(lifted(route.last()), lifted(route.first()), ROUTE)
        route.forEach { cross(it, ROUTE, lines) }
    }

    fun cone(eye: Vector3f, yaw: Float, tuning: AiProfile, color: Vector3f, lines: DebugLines) {
        val half = Math.toRadians(tuning.fieldOfView / 2.0).toFloat()
        val r = tuning.sightRange
        fun at(angle: Float) = Vector3f(eye.x + sin(angle) * r, eye.y, eye.z + cos(angle) * r)
        lines.line(eye, at(yaw - half), color)
        lines.line(eye, at(yaw + half), color)
        var previous = at(yaw - half)
        for (i in 1..ARC_SEGMENTS) {
            val next = at(yaw - half + 2f * half * i / ARC_SEGMENTS)
            lines.line(previous, next, color)
            previous = next
        }
    }

    private fun circle(center: Vector3f, radius: Float, color: Vector3f, lines: DebugLines) {
        var previous = Vector3f(center.x, center.y, center.z + radius)
        for (i in 1..CIRCLE_SEGMENTS) {
            val a = (2.0 * Math.PI * i / CIRCLE_SEGMENTS).toFloat()
            val next = Vector3f(center.x + sin(a) * radius, center.y, center.z + cos(a) * radius)
            lines.line(previous, next, color)
            previous = next
        }
    }

    private fun cross(at: Vector3f, color: Vector3f, lines: DebugLines) {
        val p = lifted(at)
        lines.line(Vector3f(p).add(-CROSS, 0f, 0f), Vector3f(p).add(CROSS, 0f, 0f), color)
        lines.line(Vector3f(p).add(0f, 0f, -CROSS), Vector3f(p).add(0f, 0f, CROSS), color)
        lines.line(p, Vector3f(p).add(0f, CROSS * 2f, 0f), color)
    }

    private fun lifted(p: Vector3f) = Vector3f(p).add(0f, LIFT, 0f)

    private const val LIFT = 0.05f
    private const val CROSS = 0.25f
    private const val ARC_SEGMENTS = 8
    private const val CIRCLE_SEGMENTS = 24
    private val SIGHT = Vector3f(0.2f, 0.85f, 0.3f)
    private val SEEING = Vector3f(0.95f, 0.2f, 0.15f)
    private val SIGHT_RAY = Vector3f(0.6f, 0.6f, 0.6f)
    private val HEARING = Vector3f(0.3f, 0.5f, 0.95f)
    private val LAST_KNOWN = Vector3f(0.95f, 0.75f, 0.1f)
    private val ROUTE = Vector3f(0.8f, 0.4f, 0.9f)
}
