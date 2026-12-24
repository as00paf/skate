package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality

/**
 * What the volumetric march spends at one graphics quality: one ray per [divisor] x [divisor] screen pixels, [steps]
 * along it, [sunSteps] towards the sun from each and [octaves] of repeated scattering.
 */
data class CloudMarchSettings(val divisor: Int, val steps: Int, val sunSteps: Int, val octaves: Int) {
    /** Pixels of the march target over [pixels] of the screen, every screen pixel covered. */
    fun size(pixels: Int): Int = (pixels + divisor - 1) / divisor

    companion object {
        private val MEDIUM = CloudMarchSettings(divisor = 4, steps = 32, sunSteps = 4, octaves = 2)
        private val HIGH = CloudMarchSettings(divisor = 2, steps = 64, sunSteps = 6, octaves = 2)
        private val ULTRA = CloudMarchSettings(divisor = 2, steps = 96, sunSteps = 6, octaves = 3)

        /** LOW marches only when the component asks for volumetric clouds, as cheaply as MEDIUM. */
        fun of(graphics: PostProcessQuality): CloudMarchSettings = when (graphics) {
            PostProcessQuality.LOW, PostProcessQuality.MEDIUM -> MEDIUM
            PostProcessQuality.HIGH -> HIGH
            PostProcessQuality.ULTRA -> ULTRA
        }
    }
}
