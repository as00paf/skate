package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality

/**
 * What the volumetric march spends at one graphics quality: one cloud texel per [divisor] x [divisor] screen
 * pixels, a quarter of them marched each frame, [steps] along the ray and [sunSteps] towards the sun from each. Every
 * quality shares the light model, so they are equally bright.
 */
data class CloudMarchSettings(val divisor: Int, val steps: Int, val sunSteps: Int) {
    /** Cloud texels over [pixels] of the screen, every screen pixel covered. */
    fun size(pixels: Int): Int = (pixels + divisor - 1) / divisor

    companion object {
        private val MEDIUM = CloudMarchSettings(divisor = 4, steps = 32, sunSteps = 4)
        private val HIGH = CloudMarchSettings(divisor = 2, steps = 48, sunSteps = 6)
        private val ULTRA = CloudMarchSettings(divisor = 2, steps = 96, sunSteps = 6)

        /** LOW marches only when the component asks for volumetric clouds, as cheaply as MEDIUM. */
        fun of(graphics: PostProcessQuality): CloudMarchSettings = when (graphics) {
            PostProcessQuality.LOW, PostProcessQuality.MEDIUM -> MEDIUM
            PostProcessQuality.HIGH -> HIGH
            PostProcessQuality.ULTRA -> ULTRA
        }
    }
}
