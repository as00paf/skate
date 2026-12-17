package com.pafoid.skate.engine.render.shadow

/**
 * Caps over a [ShadowQualityLevel], for players that need less than the lowest level (mobile). Each field only
 * lowers the level's value; [UNLIMITED], the default, leaves every level as it is, so desktop shadows do not change.
 *
 * @param maxCascadeResolution sun cascade texels per side.
 * @param maxLocalResolution spot and point light texels per side.
 * @param maxLocalLayers local shadow layers (a spot light takes one, a point light six); 0: sun shadows only.
 * @param maxDistance metres from the camera the sun's cascades cover, whatever the light's `shadowDistance`.
 */
data class ShadowBudget(
    val maxCascadeResolution: Int = Int.MAX_VALUE,
    val maxLocalResolution: Int = Int.MAX_VALUE,
    val maxLocalLayers: Int = Int.MAX_VALUE,
    val maxDistance: Float = Float.MAX_VALUE,
) {
    fun cascadeResolution(level: ShadowQualityLevel): Int = cap(level.cascadeResolution, maxCascadeResolution)

    fun localResolution(level: ShadowQualityLevel): Int = cap(level.localResolution, maxLocalResolution)

    fun localLayers(level: ShadowQualityLevel): Int = level.localLayers.coerceIn(0, maxLocalLayers.coerceAtLeast(0))

    /** The sun's shadow distance under the cap; a NaN or non-positive cap is ignored. */
    fun distance(lightDistance: Float): Float =
        if (maxDistance.isNaN() || maxDistance <= 0f) lightDistance else minOf(lightDistance, maxDistance)

    private fun cap(value: Int, max: Int): Int = minOf(value, max.coerceAtLeast(MIN_RESOLUTION))

    companion object {
        val UNLIMITED = ShadowBudget()

        /** Below this a shadow map is mostly aliasing; a smaller cap is raised to it. */
        const val MIN_RESOLUTION = 256
    }
}
