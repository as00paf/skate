package com.pafoid.skate.engine.render.vegetation

import kotlin.math.tan

/**
 * Mesh LOD selection for foliage instances (REN-29 §4.2), pure. LOD *i* is used while the instance's projected height
 * (bounding sphere, fraction of the viewport) is at least its `minScreenSize`; the last LOD is kept down to the type's
 * `cullScreenSize` (until impostors, §4.3), below which nothing is drawn. Each boundary has [HYSTERESIS] (10 %) so an
 * instance sitting on a threshold doesn't flicker: going coarser needs 10 % below it, going finer 10 % above.
 */
object VegetationLod {
    const val CULLED = -1
    const val HYSTERESIS = 0.1f

    /** Projected height of a sphere of [radius] at [distance], as a fraction of a viewport with vertical [fovYRadians]. */
    fun screenSize(radius: Float, distance: Float, fovYRadians: Float): Float {
        val d = distance.coerceAtLeast(1e-3f)
        return radius / (d * tan(fovYRadians * 0.5f).coerceAtLeast(1e-4f))
    }

    /** `1 / tan(fov / 2)`, computed once per frame: `screenSize = radius × scale / distance`. */
    fun projectionScale(fovYRadians: Float): Float = 1f / tan(fovYRadians * 0.5f).coerceAtLeast(1e-4f)

    /**
     * The LOD index for [screen] given the LODs' minimum screen sizes ([minScreen], finest first), the [cull] size and
     * the instance's [current] LOD ([CULLED] when it was not drawn).
     */
    fun select(screen: Float, minScreen: FloatArray, count: Int, cull: Float, current: Int): Int {
        if (count <= 0) return CULLED
        for (i in 0 until count) {
            val threshold = if (i == count - 1) cull else minScreen[i]
            // Boundary between LOD i and the next coarser one: easier to stay on the side the instance is on
            val stayingFine = current in 0..i
            if (screen >= threshold * (if (stayingFine) 1f - HYSTERESIS else 1f + HYSTERESIS)) return i
        }
        return CULLED
    }
}
