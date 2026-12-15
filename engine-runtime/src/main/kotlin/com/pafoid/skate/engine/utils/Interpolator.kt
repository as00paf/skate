package com.pafoid.skate.engine.utils

object Interpolator {

    /** glTF 2.0 CUBIC_SPLINE (Hermite); [deltaTime] between keyframes scales the tangents. */
    fun cubicSpline(
        p0: Float, m0: Float,
        p1: Float, m1: Float,
        t: Float,
        deltaTime: Float
    ): Float {
        val t2 = t * t
        val t3 = t2 * t

        val h00 = 2 * t3 - 3 * t2 + 1
        val h10 = t3 - 2 * t2 + t
        val h01 = -2 * t3 + 3 * t2
        val h11 = t3 - t2

        return h00 * p0 + h10 * deltaTime * m0 + h01 * p1 + h11 * deltaTime * m1
    }
}
