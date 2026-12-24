package com.pafoid.skate.engine.gameplay.weapons

import org.joml.Vector3f
import kotlin.math.cos

/** How strongly a flash blinds someone, from 0 to 1. No engine references. */
object Flash {
    private const val FULL_ANGLE = 45.0
    private const val NO_ANGLE = 85.0
    private const val FULL_SHARE = 0.5f
    private const val AT_THE_EYE = 0.05f
    private val FULL_COS = cos(Math.toRadians(FULL_ANGLE)).toFloat()
    private val NO_COS = cos(Math.toRadians(NO_ANGLE)).toFloat()

    /** For an [eye] looking along [forward] (unit): full within 45° and half the radius, none from 85° or behind. */
    fun strength(eye: Vector3f, forward: Vector3f, point: Vector3f, radius: Float): Float {
        val distance = eye.distance(point)
        if (radius <= 0f || distance >= radius) return 0f
        val near = ((1f - distance / radius) / (1f - FULL_SHARE)).coerceAtMost(1f)
        return if (distance < AT_THE_EYE) near else near * facing(eye, forward, point, distance)
    }

    private fun facing(eye: Vector3f, forward: Vector3f, point: Vector3f, distance: Float): Float {
        val facing = Vector3f(point).sub(eye).div(distance).dot(forward)
        return ((facing - NO_COS) / (FULL_COS - NO_COS)).coerceIn(0f, 1f)
    }
}
