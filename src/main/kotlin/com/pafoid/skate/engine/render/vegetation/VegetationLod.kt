package com.pafoid.skate.engine.render.vegetation

import kotlin.math.tan

/**
 * LOD *i* is used while the projected height (bounding sphere, fraction of the viewport) is at least its
 * `minScreenSize`; the last LOD lasts down to `cullScreenSize`. Each boundary has [HYSTERESIS] so an instance on a
 * threshold doesn't flicker.
 */
object VegetationLod {
    const val CULLED = -1
    const val HYSTERESIS = 0.1f

    /** Fraction of the viewport. */
    fun screenSize(radius: Float, distance: Float, fovYRadians: Float): Float {
        val d = distance.coerceAtLeast(1e-3f)
        return radius / (d * tan(fovYRadians * 0.5f).coerceAtLeast(1e-4f))
    }

    /** Computed once per frame: `screenSize = radius × scale / distance`. */
    fun projectionScale(fovYRadians: Float): Float = 1f / tan(fovYRadians * 0.5f).coerceAtLeast(1e-4f)

    /** [minScreen] is finest first; [current] is [CULLED] when the instance was not drawn. */
    fun select(screen: Float, minScreen: FloatArray, count: Int, cull: Float, current: Int): Int {
        if (count <= 0) return CULLED
        for (i in 0 until count) {
            val threshold = if (i == count - 1) cull else minScreen[i]
            // Easier to stay on the side the instance is on
            val stayingFine = current in 0..i
            if (screen >= threshold * (if (stayingFine) 1f - HYSTERESIS else 1f + HYSTERESIS)) return i
        }
        return CULLED
    }
}
