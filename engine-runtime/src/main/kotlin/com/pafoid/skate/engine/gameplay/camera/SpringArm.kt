package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.utils.CameraMotion

object SpringArm {

    /** [hitFraction] null when nothing was hit. Never shorter than [minLength], or [desired] if that is shorter. */
    fun clampedLength(desired: Float, hitFraction: Float?, minLength: Float): Float {
        if (hitFraction == null || !hitFraction.isFinite()) return desired
        val floor = minOf(minLength, desired)
        return (desired * hitFraction.coerceIn(0f, 1f)).coerceIn(floor, desired)
    }

    /** Shortens at once, so the camera never sees through the obstacle for a frame; lengthens smoothly. */
    fun smoothed(current: Float, allowed: Float, returnSharpness: Float, dt: Float): Float =
        if (allowed <= current) allowed else current + (allowed - current) * CameraMotion.smoothing(returnSharpness, dt)
}
