package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.render.post.PostProcessConfig

/**
 * Resolved state of the post-processing stack: what runs this frame.
 *
 * Since REN-45 the pass rewrites it every frame from the project defaults, the scene's overrides and the quality cap
 * ([com.pafoid.skate.engine.render.post.PostProcessResolver]); edit those, not this object.
 *
 * Holds the enable flag and the tunable parameters of every [PostEffect] and
 * resolves which effects have to run for the current frame, in the canonical
 * [PostEffect.DEFAULT_PIPELINE] order. All logic here is pure and unit-testable
 * without a GL context.
 *
 * @param bloomEnabled Whether the bloom effect is enabled.
 * @param bloomIntensity Bloom strength multiplier.
 * @param bloomThreshold Bright threshold the bloom effect reacts to.
 * @param tonemappingEnabled Whether ACES tonemapping is enabled.
 * @param acesExposure Exposure applied during ACES tonemapping.
 * @param gammaCorrectionEnabled Whether gamma correction is enabled.
 * @param gammaValue Linear-to-sRGB gamma exponent.
 * @param fxaaEnabled Whether FXAA anti-aliasing is enabled.
 * @param fxaaStrength Mix factor between the original image and the FXAA result.
 * @param ssaoEnabled Whether screen-space ambient occlusion is enabled.
 * @param ssaoRadius Ambient occlusion radius in depth samples.
 * @param ssaoIntensity Ambient occlusion strength.
 */
class PostProcessSettings {

    var bloomEnabled: Boolean = true
    var bloomIntensity: Float = 0.05f
    var bloomThreshold: Float = 1.0f

    // Off by default: the scene shader already tonemaps (Reinhard) and gamma-corrects into the LDR scene target, so
    // these would apply a second time and wash the image out. Enable them once the scene renders to an HDR target.
    var tonemappingEnabled: Boolean = false
    var acesExposure: Float = 1.0f

    var gammaCorrectionEnabled: Boolean = false
    var gammaValue: Float = 2.2f

    var fxaaEnabled: Boolean = true
    var fxaaStrength: Float = 0.9f

    var ssaoEnabled: Boolean = false
    var ssaoRadius: Float = 1.5f
    var ssaoIntensity: Float = 0.8f

    /**
     * Screen-space reflection steps for water (REN-29 §6.3, task 8): 0 = IBL reflections only (Low), 16 (Medium),
     * 32 (High and Ultra). Not a post effect: the water pass reads it.
     */
    var ssrSteps: Int = SSR_STEPS_MEDIUM

    /** The canonical post-processing pipeline order. */
    val pipelineOrder: List<PostEffect>
        get() = PostEffect.DEFAULT_PIPELINE

    /** Returns true when the given effect is currently enabled. */
    fun isEnabled(effect: PostEffect): Boolean = when (effect) {
        PostEffect.SSAO -> ssaoEnabled
        PostEffect.BLOOM -> bloomEnabled
        PostEffect.TONEMAPPING -> tonemappingEnabled
        PostEffect.GAMMA_CORRECTION -> gammaCorrectionEnabled
        PostEffect.FXAA -> fxaaEnabled
    }

    /** Enables or disables the given effect and clamps its parameters. */
    fun setEnabled(effect: PostEffect, enabled: Boolean) {
        when (effect) {
            PostEffect.SSAO -> {
                ssaoEnabled = enabled
                if (enabled) ssaoIntensity = ssaoIntensity.coerceIn(0f, 1f)
            }
            PostEffect.BLOOM -> {
                bloomEnabled = enabled
                if (enabled) bloomIntensity = bloomIntensity.coerceIn(0f, 5f)
            }
            PostEffect.TONEMAPPING -> tonemappingEnabled = enabled
            PostEffect.GAMMA_CORRECTION -> gammaCorrectionEnabled = enabled
            PostEffect.FXAA -> {
                fxaaEnabled = enabled
                if (enabled) fxaaStrength = fxaaStrength.coerceIn(0f, 1f)
            }
        }
    }

    /** Toggles the given effect and returns the new enabled state. */
    fun toggle(effect: PostEffect): Boolean {
        val next = !isEnabled(effect)
        setEnabled(effect, next)
        return next
    }

    /** Returns the enabled effects in canonical pipeline order. */
    fun enabledEffects(): List<PostEffect> = pipelineOrder.filter { isEnabled(it) }

    /** Returns true when at least one post-processing effect is enabled. */
    fun isAnyEnabled(): Boolean = enabledEffects().isNotEmpty()

    /** Returns the number of enabled effects. */
    fun enabledCount(): Int = enabledEffects().size

    /** Restores all effects and parameters to their defaults. */
    fun reset() {
        bloomEnabled = true
        bloomIntensity = 0.05f
        bloomThreshold = 1.0f

        tonemappingEnabled = false
        acesExposure = 1.0f

        gammaCorrectionEnabled = false
        gammaValue = 2.2f

        fxaaEnabled = true
        fxaaStrength = 0.9f

        ssaoEnabled = false
        ssaoRadius = 1.5f
        ssaoIntensity = 0.8f
        ssrSteps = SSR_STEPS_MEDIUM
    }

    /** Returns a copy so callers cannot mutate shared state unintentionally. */
    fun copy(): PostProcessSettings {
        val copy = PostProcessSettings()
        copy.bloomEnabled = bloomEnabled
        copy.bloomIntensity = bloomIntensity
        copy.bloomThreshold = bloomThreshold
        copy.tonemappingEnabled = tonemappingEnabled
        copy.acesExposure = acesExposure
        copy.gammaCorrectionEnabled = gammaCorrectionEnabled
        copy.gammaValue = gammaValue
        copy.fxaaEnabled = fxaaEnabled
        copy.fxaaStrength = fxaaStrength
        copy.ssaoEnabled = ssaoEnabled
        copy.ssaoRadius = ssaoRadius
        copy.ssaoIntensity = ssaoIntensity
        copy.ssrSteps = ssrSteps
        return copy
    }

    companion object {
        /** Default post-processing state used when none is configured. */
        val DEFAULT: PostProcessSettings = PostProcessSettings()

        const val SSR_STEPS_MEDIUM = 16
        const val SSR_STEPS_HIGH = 32
    }
}

/**
 * Former preset table. Since REN-45 the quality tier no longer writes effect values: it only caps the stack
 * ([com.pafoid.skate.engine.render.post.PostProcessQualityCap]) and the authored values come from the project and
 * scene ([com.pafoid.skate.engine.render.post.PostProcessResolver]).
 */
object PostProcessQualityPreset {

    /**
     * Sets the shared config's quality tier; [settings] is ignored (the pass re-resolves it every frame).
     * Kept for `GameMain` until it sets `PostProcessConfig.shared.quality` itself; new code uses the config.
     */
    @Suppress("UNUSED_PARAMETER")
    fun apply(quality: PostProcessQuality, settings: PostProcessSettings) {
        PostProcessConfig.shared.quality = quality
    }
}
