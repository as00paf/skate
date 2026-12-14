package com.pafoid.skate.engine.render.renderer

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * CPU mirror of `debugLine2D.glsl`; keep in sync. Only `gl_FragDepth` moves: pulling the vertex lifted long axes above
 * the floor on screen. At grazing angles one floor pixel spans `depth² · pixelAngle / heightDiff`, far more than
 * [BASE_PULL].
 */
object GroundDepthPull {
    const val BASE_PULL = 0.001f
    const val GROUND_PULL_PIXELS = 2.5f
    private const val MIN_HEIGHT = 0.05f
    private const val MAX_FRACTION = 0.5f

    /** At the centre of a perspective view. */
    fun pixelAngle(fovYRadians: Float, viewportHeightPx: Int): Float = 2f * tan(fovYRadians / 2f) / max(viewportHeightPx, 1)

    fun viewDepthPull(depth: Float, heightDiff: Float, pixelAngle: Float, ground: Boolean): Float {
        if (depth <= 0f) return 0f
        var pull = depth * BASE_PULL
        if (ground) pull += GROUND_PULL_PIXELS * depth * depth * pixelAngle / max(abs(heightDiff), MIN_HEIGHT)
        return min(pull, depth * MAX_FRACTION)
    }
}
