package com.pafoid.skate.engine.gameplay.traversal

import org.joml.Vector3f
import kotlin.math.abs

/** Where he stands on a top, which may slope. */
internal class TopStand(
    val feet: Vector3f,
    /** Metres the top rises over the feet within the width of his body. */
    val rise: Float,
)

/**
 * [inset] metres in from [edge] on the plane the top has there. [normal] points away from the wall; no top is a level
 * one.
 */
internal fun Probe.standOn(edge: Vector3f, normal: Vector3f, inset: Float, radius: Float): TopStand {
    val near = Vector3f(edge).fma(-NEAR, normal)
    val top = ray(Vector3f(near).add(0f, REACH, 0f), Vector3f(near).sub(0f, REACH, 0f))
    val up = top?.normal?.takeIf { it.y >= MIN_UP }
    val away = if (up == null) 0f else -up.dot(normal) / up.y
    val aside = if (up == null) 0f else -up.dot(LedgePlanner.rightOf(Vector3f(normal).negate())) / up.y
    val feet = Vector3f(edge).fma(-inset, normal).add(0f, -away * inset, 0f)
    return TopStand(feet, (abs(away) + abs(aside)) * radius)
}

/** Metres. */
private const val NEAR = 0.05f
private const val REACH = 0.3f
private const val MIN_UP = 0.8f
