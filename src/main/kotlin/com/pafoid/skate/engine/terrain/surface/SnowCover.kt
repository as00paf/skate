package com.pafoid.skate.engine.terrain.surface

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Global snow cover (REN-44 §7, human Q3; REN-65): how much snow `EnvironmentComponent.snowCover` lays on a terrain
 * point, without editing biomes. Snow settles on high, flat ground first: the snow line comes down from the top of the
 * terrain (its height scale) to its origin as the cover goes from 0 to 1, and snow holds on steeper slopes as it
 * thickens. `terrain.glsl` (`snowWeight`) mirrors [weight]; [SurfaceQueries] uses it so physics and audio feel the snow
 * the player sees.
 */
object SnowCover {
    /** Width of the fade below the snow line, as a fraction of the height scale. */
    const val BAND = 0.1f

    /** Steepest slope (degrees) snow holds on at a thin cover, and how much steeper at a full one. */
    const val SLOPE_MIN = 25f
    const val SLOPE_RANGE = 20f

    /** Slope fade (degrees) above the steepest slope that holds snow. */
    const val SLOPE_FADE = 8f

    /** Covers under 1 / [RAMP] dust the ground instead of whitening it. */
    const val RAMP = 4f

    /** Smallest height scale used (metres), so a flat terrain still has a fade band. */
    const val MIN_HEIGHT_SCALE = 1f

    /** Above this weight a point counts as snow ([SurfaceQueries.surfaceAt], the surface debug view). */
    const val SURFACE_THRESHOLD = 0.5f

    /**
     * The snow weight (0..1) at a point [localHeight] metres above the terrain's origin, on ground whose normal has a
     * vertical component [normalY], for a terrain of [heightScale] metres under a [cover] (0..1).
     */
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

    /** Index of the first of [surfaces] that is snow, or -1 (the shader then uses a plain snow colour). */
    fun snowLayer(surfaces: List<SurfaceType>): Int = surfaces.indexOfFirst { it.id == SurfaceTypes.SNOW.id }

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
