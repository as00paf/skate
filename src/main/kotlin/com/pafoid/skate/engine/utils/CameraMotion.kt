package com.pafoid.skate.engine.utils

import kotlin.math.exp

/** Keyboard motion and transitions scale by the real frame time; mouse look uses input deltas, which do not depend on it. */
object CameraMotion {
    /** So a hitch (loading, breakpoint) cannot fling the camera. */
    const val MAX_DT = 0.1f

    /** Negative or non-finite frame times move nothing. */
    fun clampDt(dt: Float): Float = if (dt.isFinite()) dt.coerceIn(0f, MAX_DT) else 0f

    fun step(speed: Float, dt: Float): Float = speed * clampDt(dt)

    /** Exponential approach at [sharpness] per second: two frames of dt/2 equal one frame of dt. */
    fun smoothing(sharpness: Float, dt: Float): Float = 1f - exp(-sharpness * clampDt(dt))
}
