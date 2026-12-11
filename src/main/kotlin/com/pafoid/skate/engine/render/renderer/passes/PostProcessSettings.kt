package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.render.post.PostProcessConfig

/**
 * What runs this frame. The pass rewrites it every frame from the project defaults, the scene's overrides and the
 * quality cap ([com.pafoid.skate.engine.render.post.PostProcessResolver]): edit those, not this object.
 *
 * @param gammaValue Linear-to-sRGB gamma exponent.
 * @param fxaaStrength Mix factor between the original image and the FXAA result.
 * @param ssaoRadius Ambient occlusion radius in depth samples.
 */
class PostProcessSettings {

    var bloomEnabled: Boolean = true
    var bloomIntensity: Float = 0.05f
    var bloomThreshold: Float = 1.0f

    // Off by default: the scene shader already tonemaps (Reinhard) and gamma-corrects into the LDR scene target, so
    // these would apply a second time and wash the image out.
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
     * Water screen-space reflection steps: 0 = IBL reflections only (Low), 16 (Medium), 32 (High and Ultra). Not a post
     * effect: the water pass reads it.
     */
    var ssrSteps: Int = SSR_STEPS_MEDIUM

    val pipelineOrder: List<PostEffect>
        get() = PostEffect.DEFAULT_PIPELINE

    fun isEnabled(effect: PostEffect): Boolean = when (effect) {
        PostEffect.SSAO -> ssaoEnabled
        PostEffect.BLOOM -> bloomEnabled
        PostEffect.TONEMAPPING -> tonemappingEnabled
        PostEffect.GAMMA_CORRECTION -> gammaCorrectionEnabled
        PostEffect.FXAA -> fxaaEnabled
    }

    /** Clamps its parameters. */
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

    /** Returns the new state. */
    fun toggle(effect: PostEffect): Boolean {
        val next = !isEnabled(effect)
        setEnabled(effect, next)
        return next
    }

    /** In canonical pipeline order. */
    fun enabledEffects(): List<PostEffect> = pipelineOrder.filter { isEnabled(it) }

    fun isAnyEnabled(): Boolean = enabledEffects().isNotEmpty()

    fun enabledCount(): Int = enabledEffects().size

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
        val DEFAULT: PostProcessSettings = PostProcessSettings()

        const val SSR_STEPS_MEDIUM = 16
        const val SSR_STEPS_HIGH = 32
    }
}

/**
 * The quality tier no longer writes effect values: it only caps the stack
 * ([com.pafoid.skate.engine.render.post.PostProcessQualityCap]).
 */
object PostProcessQualityPreset {

    /**
     * [settings] is ignored (the pass re-resolves it every frame). Kept for `GameMain` until it sets
     * `PostProcessConfig.shared.quality` itself.
     */
    @Suppress("UNUSED_PARAMETER")
    fun apply(quality: PostProcessQuality, settings: PostProcessSettings) {
        PostProcessConfig.shared.quality = quality
    }
}
