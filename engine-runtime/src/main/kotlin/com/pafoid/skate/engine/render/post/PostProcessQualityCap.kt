package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostEffect
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings

/**
 * Only switches expensive effects off (LOW: SSAO, bloom, FXAA; MEDIUM: SSAO) and sets SSR steps (0, 16, 32, 64).
 * Tonemapping and gamma are never capped: cheap, and switching them off changes the colours.
 */
object PostProcessQualityCap {
    private val EFFECTS: Array<PostEffect> = PostEffect.entries.toTypedArray()

    fun allows(quality: PostProcessQuality, effect: PostEffect): Boolean = when (effect) {
        PostEffect.TONEMAPPING, PostEffect.GAMMA_CORRECTION -> true
        PostEffect.SSAO -> quality >= PostProcessQuality.HIGH
        PostEffect.BLOOM, PostEffect.FXAA -> quality >= PostProcessQuality.MEDIUM
    }

    fun ssrSteps(quality: PostProcessQuality): Int = when (quality) {
        PostProcessQuality.LOW -> 0
        PostProcessQuality.MEDIUM -> PostProcessSettings.SSR_STEPS_MEDIUM
        PostProcessQuality.HIGH -> PostProcessSettings.SSR_STEPS_HIGH
        PostProcessQuality.ULTRA -> PostProcessSettings.SSR_STEPS_ULTRA
    }

    fun apply(quality: PostProcessQuality, settings: PostProcessSettings) {
        for (i in EFFECTS.indices) {
            val effect = EFFECTS[i]
            if (!allows(quality, effect) && settings.isEnabled(effect)) settings.setEnabled(effect, false)
        }
        settings.ssrSteps = ssrSteps(quality)
    }
}
