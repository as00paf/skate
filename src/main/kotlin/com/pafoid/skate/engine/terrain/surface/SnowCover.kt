package com.pafoid.skate.engine.terrain.surface

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Snow settles on high, flat ground first: the snow line comes down from the top of the terrain (its height scale) to
 * its origin as the cover goes from 0 to 1, and holds on steeper slopes as it thickens. `terrain.glsl` (`snowWeight`)
 * mirrors [weight]; [SurfaceQueries] uses it so physics and audio feel the snow the player sees.
 */
object SnowCover {
    /** Fraction of the height scale. */
    const val BAND = 0.1f

    /** Degrees at a thin cover; [SLOPE_RANGE] more at a full one. */
    const val SLOPE_MIN = 25f
    const val SLOPE_RANGE = 20f

    /** Degrees. */
    const val SLOPE_FADE = 8f

    /** Covers under 1 / [RAMP] dust the ground instead of whitening it. */
    const val RAMP = 4f

    /** Metres, so a flat terrain still has a fade band. */
    const val MIN_HEIGHT_SCALE = 1f

    /** Above this weight a point counts as snow. */
    const val SURFACE_THRESHOLD = 0.5f

    /** [localHeight] above the terrain's origin; [normalY] is the ground normal's vertical component. */
    fun weight(cover: Float, localHeight: Float, heightScale: Float, normalY: Float): Float {
        if (!(cover > 0f)) return 0f
        val c = min(cover, 1f)
        val scale = max(heightScale, MIN_HEIGHT_SCALE)
        val line = (1f - c) * scale
        val high = smoothstep(line - BAND * scale, line, localHeight)
        val maxSlope = Math.toRadians((SLOPE_MIN + SLOPE_RANGE * c).toDouble())
        val fade = Math.toRadians(SLOPE_FADE.toDouble())
        val flat = smoothstep(cos(maxSlope + fade).toFloat(), cos(maxSlope).toFloat(), normalY)
        return high * flat * min(1f, c * RAMP)
    }

    /** -1: the shader uses a plain snow colour. */
    fun snowLayer(surfaces: List<SurfaceType>): Int = surfaces.indexOfFirst { it.id == SurfaceTypes.SNOW.id }

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
