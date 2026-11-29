package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostEffect
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings

/**
 * What the quality tier allows (REN-45 §4, human decision Q1): it only switches expensive effects off and sets SSR
 * steps; it never changes an authored value and never switches an effect on. Tonemapping and gamma are never capped:
 * they are cheap, and switching them off changes the colours.
 *
 * | Quality | SSAO | Bloom | FXAA | SSR steps |
 * |---|---|---|---|---|
 * | LOW | off | off | off | 0 |
 * | MEDIUM | off | authored | authored | 16 |
 * | HIGH / ULTRA | authored | authored | authored | 32 |
 */
object PostProcessQualityCap {
    private val EFFECTS: Array<PostEffect> = PostEffect.entries.toTypedArray()

    /** True when [quality] lets [effect] run (if it is authored on). */
    fun allows(quality: PostProcessQuality, effect: PostEffect): Boolean = when (effect) {
        PostEffect.TONEMAPPING, PostEffect.GAMMA_CORRECTION -> true
        PostEffect.SSAO -> quality >= PostProcessQuality.HIGH
        PostEffect.BLOOM, PostEffect.FXAA -> quality >= PostProcessQuality.MEDIUM
    }

    /** Water screen-space reflection steps at [quality]. */
    fun ssrSteps(quality: PostProcessQuality): Int = when (quality) {
        PostProcessQuality.LOW -> 0
        PostProcessQuality.MEDIUM -> PostProcessSettings.SSR_STEPS_MEDIUM
        PostProcessQuality.HIGH, PostProcessQuality.ULTRA -> PostProcessSettings.SSR_STEPS_HIGH
    }

    /** Switches off, in [settings], every effect [quality] does not allow, and sets the SSR steps. */
    fun apply(quality: PostProcessQuality, settings: PostProcessSettings) {
        for (i in EFFECTS.indices) {
            val effect = EFFECTS[i]
            if (!allows(quality, effect) && settings.isEnabled(effect)) settings.setEnabled(effect, false)
        }
        settings.ssrSteps = ssrSteps(quality)
    }
}
