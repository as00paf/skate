package com.pafoid.skate.engine.render.clouds

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The CPU mirror of the cloud shaders' geometry (`cloud_common.glsl`), testable without a GPU; [CloudLighting] mirrors
 * the light.
 * Heights are metres above the ground at the camera; the planet centre is [PLANET_RADIUS] below it.
 */
object CloudMath {
    const val PLANET_RADIUS = 6_360_000f

    /** The weather map covers this many metres before it repeats. */
    const val WEATHER_SCALE = 20_000f

    /** Clouds fade out completely this far along the view ray. */
    const val FADE_DISTANCE = 80_000f

    /**
     * Distance along a unit view ray with vertical component [dirY], from a camera [cameraHeight] metres up, to the
     * sphere [altitude] metres above the ground; -1 when the ray misses it (a camera above the layer looking up). The
     * form avoids subtracting squares of the planet radius, which a float cannot hold.
     */
    fun shellDistance(cameraHeight: Float, dirY: Float, altitude: Float, planetRadius: Float = PLANET_RADIUS): Float {
        val b = (planetRadius + cameraHeight) * dirY
        val c = (cameraHeight - altitude) * (2f * planetRadius + cameraHeight + altitude)
        val disc = b * b - c
        if (disc < 0f) return -1f
        val root = sqrt(disc)
        return if (c < 0f) {
            if (b >= 0f) -c / (b + root) else root - b
        } else {
            if (b >= 0f) -1f else c / (root - b)
        }
    }

    /** Metres above the ground at distance [t] along that ray, which rises over the curved planet. */
    fun layerHeight(cameraHeight: Float, dirY: Float, t: Float, planetRadius: Float = PLANET_RADIUS): Float =
        cameraHeight + t * dirY + t * t * (1f - dirY * dirY) / (2f * (planetRadius + cameraHeight))

    /** Segment of the ray inside the layer [base, base + thickness]: (enter, exit), or null when the ray misses it. */
    fun shellSegment(cameraHeight: Float, dirY: Float, base: Float, thickness: Float): Pair<Float, Float>? {
        val top = base + thickness
        return when {
            cameraHeight < base -> {
                val enter = shellDistance(cameraHeight, dirY, base)
                val exit = shellDistance(cameraHeight, dirY, top)
                if (enter < 0f || exit < 0f) null else enter to exit
            }
            cameraHeight > top -> {
                val enter = shellDistance(cameraHeight, dirY, top)
                if (enter < 0f) return null
                val bottom = shellDistance(cameraHeight, dirY, base)
                enter to (if (bottom < 0f) enter + thickness * 4f else bottom)
            }
            else -> {
                val up = shellDistance(cameraHeight, dirY, top)
                val down = shellDistance(cameraHeight, dirY, base)
                0f to (if (down >= 0f) minOf(up, down) else up)
            }
        }
    }

    fun remap(v: Float, lo: Float, hi: Float, newLo: Float = 0f, newHi: Float = 1f): Float =
        newLo + (v - lo) / (hi - lo).coerceAtLeast(1e-6f) * (newHi - newLo)

    /**
     * Density by normalised height in the layer (0 base, 1 top) for a cloud [type] between stratus (0: thin, low) and
     * cumulus (1: tall, rounded base and top).
     */
    fun heightGradient(type: Float, h: Float): Float {
        if (h <= 0f || h >= 1f) return 0f
        val stratus = smoothstep(0f, 0.08f, h) * (1f - smoothstep(0.15f, 0.3f, h))
        val cumulus = smoothstep(0f, 0.15f, h) * (1f - smoothstep(0.6f, 0.95f, h))
        return stratus + (cumulus - stratus) * type.coerceIn(0f, 1f)
    }

    /** Local coverage from the global [coverage] and the weather map's coverage texel [weather]. */
    fun localCoverage(coverage: Float, weather: Float): Float = (coverage * (0.5f + weather)).coerceIn(0f, 1f)

    /**
     * The flat layer's density at one point: the [shape] noise kept where it rises above the coverage threshold,
     * [erosion] times the [detail] noise taken away at the edges, times [density].
     */
    fun flatDensity(shape: Float, detail: Float, coverage: Float, erosion: Float, density: Float): Float {
        val base = remap(shape, 1f - coverage, 1f).coerceIn(0f, 1f)
        val eroded = remap(base, detail * erosion * (1f - base), 1f).coerceIn(0f, 1f)
        return eroded * density
    }

    /** Fraction of the clouds left at distance [t] along the view ray, fading to nothing at [FADE_DISTANCE]. */
    fun distanceFade(t: Float): Float = 1f - smoothstep(FADE_DISTANCE * 0.3f, FADE_DISTANCE, t)

    /** Drift of the cloud field after [time] seconds of wind blowing towards [directionDeg] at [speed] m/s (x, z). */
    fun windOffset(directionDeg: Float, speed: Float, time: Float): Pair<Float, Float> {
        val r = Math.toRadians(directionDeg.toDouble())
        val d = speed * time
        return (sin(r) * d).toFloat() to (cos(r) * d).toFloat()
    }

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
