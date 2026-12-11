package com.pafoid.skate.engine.render.renderer

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

/**
 * CPU mirror of `editor_grid.glsl` for tests; keep the two in sync ([GridRenderer] uploads these constants).
 *
 * - **Spacing (LOD):** each pixel picks its level from how many world units it covers. As the camera moves away, minor
 *   lines fade out and the next level takes over (the old major lines become minor), so lines never pack tighter than
 *   [MIN_PIXELS_BETWEEN_LINES].
 * - **Anti-aliasing:** distance to a line is measured in pixels with screen-space derivatives, so a line keeps its
 *   pixel width at any distance or angle and never thickens at grazing angles.
 * - **Distance fade:** the fade range grows with the camera height, between the grid component's min and max extent.
 */
object GridMath {
    /** Lines of a level fade out as they get closer than this on screen. */
    const val MIN_PIXELS_BETWEEN_LINES = 4f

    const val MINOR_LINE_WIDTH_PX = 1f
    const val MAJOR_LINE_WIDTH_PX = 1.5f
    const val AXIS_LINE_WIDTH_PX = 2f

    /** Axes are opaque. */
    const val MINOR_OPACITY = 0.5f
    const val MAJOR_OPACITY = 0.85f

    /** Before clamping to the extent range. */
    const val FADE_DISTANCE_PER_HEIGHT = 40f

    const val FADE_START_FRACTION = 0.3f

    /** World units. */
    data class Lod(val level: Float, val minor: Float, val major: Float, val nextMajor: Float) {
        /** 0: minor lines fully visible; 1: gone (the next level takes over). */
        val fade: Float get() = level - floor(level)
    }

    /** At least 2. */
    fun ratio(minorStep: Float, majorStep: Float): Float = max(majorStep / minorStep, 2f)

    /** 0 when minor lines are wide apart. */
    fun lodLevel(unitsPerPixel: Float, minorStep: Float, ratio: Float): Float {
        val x = unitsPerPixel * MIN_PIXELS_BETWEEN_LINES / minorStep
        if (x <= 0f) return 0f
        return max(0f, (ln(x) / ln(ratio)) + 1f)
    }

    fun lod(unitsPerPixel: Float, minorStep: Float, ratio: Float): Lod {
        val level = lodLevel(unitsPerPixel, minorStep, ratio)
        val minor = minorStep * ratio.pow(floor(level))
        return Lod(level, minor, minor * ratio, minor * ratio * ratio)
    }

    /** [unitsPerPixel] along that axis is the shader's `fwidth`. */
    fun pixelDistance(coord: Float, step: Float, unitsPerPixel: Float): Float {
        val c = coord / step
        val toLine = abs((c - 0.5f) - floor(c - 0.5f) - 0.5f) // cells to the nearest line
        return toLine * step / max(unitsPerPixel, 1e-6f)
    }

    /** A one-pixel anti-aliased edge. */
    fun coverage(distancePx: Float, widthPx: Float): Float = (widthPx * 0.5f + 0.5f - distancePx).coerceIn(0f, 1f)

    fun fadeEnd(cameraHeight: Float, minExtent: Float, maxExtent: Float): Float =
        (max(abs(cameraHeight), 1f) * FADE_DISTANCE_PER_HEIGHT).coerceIn(minExtent, max(minExtent, maxExtent))

    fun fadeStart(fadeEnd: Float): Float = fadeEnd * FADE_START_FRACTION

    fun distanceFade(horizontalDistance: Float, fadeStart: Float, fadeEnd: Float): Float =
        1f - smoothstep(fadeStart, fadeEnd, horizontalDistance)

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
