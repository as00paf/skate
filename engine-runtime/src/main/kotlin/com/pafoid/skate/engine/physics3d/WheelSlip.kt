package com.pafoid.skate.engine.physics3d

import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max

/** Tyre slip as Jolt's `WheelWV` defines it, for every backend. */
internal object WheelSlip {
    private const val MIN_SPEED = 1e-3f

    /** |[wheelSpeed] − [groundSpeed]| / [groundSpeed], both along the wheel. */
    fun longitudinal(wheelSpeed: Float, groundSpeed: Float): Float =
        abs(wheelSpeed - groundSpeed) / max(MIN_SPEED, abs(groundSpeed))

    /** Angle in radians between the wheel and [relative], its velocity along the ground ([groundSpeed] forward). */
    fun lateral(relative: Vector3f, groundSpeed: Float): Float {
        val speed = relative.length()
        return if (speed < MIN_SPEED) 0f else acos((abs(groundSpeed) / speed).coerceAtMost(1f))
    }
}
