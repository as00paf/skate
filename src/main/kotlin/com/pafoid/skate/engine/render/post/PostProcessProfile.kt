package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.post.PostProcessParam.BLOOM_ENABLED
import com.pafoid.skate.engine.render.post.PostProcessParam.BLOOM_INTENSITY
import com.pafoid.skate.engine.render.post.PostProcessParam.BLOOM_THRESHOLD
import com.pafoid.skate.engine.render.post.PostProcessParam.FXAA_ENABLED
import com.pafoid.skate.engine.render.post.PostProcessParam.FXAA_STRENGTH
import com.pafoid.skate.engine.render.post.PostProcessParam.GAMMA_ENABLED
import com.pafoid.skate.engine.render.post.PostProcessParam.GAMMA_VALUE
import com.pafoid.skate.engine.render.post.PostProcessParam.SSAO_ENABLED
import com.pafoid.skate.engine.render.post.PostProcessParam.SSAO_INTENSITY
import com.pafoid.skate.engine.render.post.PostProcessParam.SSAO_RADIUS
import com.pafoid.skate.engine.render.post.PostProcessParam.TONEMAPPING_ENABLED
import com.pafoid.skate.engine.render.post.PostProcessParam.TONEMAPPING_EXPOSURE
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings
import kotlinx.serialization.Serializable

/**
 * The authored look of the post-processing stack (REN-45 §3.2): every [PostProcessParam], saved as project defaults
 * (`Project.postProcess`) and as per-scene override values ([PostProcessComponent.values]). Immutable, so an undo
 * command just keeps the before and after profiles. Defaults match the engine's historical defaults.
 *
 * Not in here: SSR steps, which only the quality preset decides ([PostProcessQualityCap]).
 */
@Serializable
data class PostProcessProfile(
    val ssaoEnabled: Boolean = false,
    val ssaoRadius: Float = 1.5f,
    val ssaoIntensity: Float = 0.8f,
    val bloomEnabled: Boolean = true,
    val bloomIntensity: Float = 0.05f,
    val bloomThreshold: Float = 1.0f,
    // Off by default: the scene shader already tonemaps and gamma-corrects into the LDR scene target
    val tonemappingEnabled: Boolean = false,
    val tonemappingExposure: Float = 1.0f,
    val gammaEnabled: Boolean = false,
    val gammaValue: Float = 2.2f,
    val fxaaEnabled: Boolean = true,
    val fxaaStrength: Float = 0.9f,
) {

    /** The on/off value of a toggle [param]. */
    fun getBoolean(param: PostProcessParam): Boolean = when (param) {
        SSAO_ENABLED -> ssaoEnabled
        BLOOM_ENABLED -> bloomEnabled
        TONEMAPPING_ENABLED -> tonemappingEnabled
        GAMMA_ENABLED -> gammaEnabled
        FXAA_ENABLED -> fxaaEnabled
        else -> throw IllegalArgumentException("$param is not a toggle")
    }

    /** The value of a float [param]. */
    fun getFloat(param: PostProcessParam): Float = when (param) {
        SSAO_RADIUS -> ssaoRadius
        SSAO_INTENSITY -> ssaoIntensity
        BLOOM_INTENSITY -> bloomIntensity
        BLOOM_THRESHOLD -> bloomThreshold
        TONEMAPPING_EXPOSURE -> tonemappingExposure
        GAMMA_VALUE -> gammaValue
        FXAA_STRENGTH -> fxaaStrength
        else -> throw IllegalArgumentException("$param is a toggle")
    }

    /** A copy with toggle [param] set to [value]. */
    fun with(param: PostProcessParam, value: Boolean): PostProcessProfile = when (param) {
        SSAO_ENABLED -> copy(ssaoEnabled = value)
        BLOOM_ENABLED -> copy(bloomEnabled = value)
        TONEMAPPING_ENABLED -> copy(tonemappingEnabled = value)
        GAMMA_ENABLED -> copy(gammaEnabled = value)
        FXAA_ENABLED -> copy(fxaaEnabled = value)
        else -> throw IllegalArgumentException("$param is not a toggle")
    }

    /** A copy with float [param] set to [value], clamped to the param's range. */
    fun with(param: PostProcessParam, value: Float): PostProcessProfile {
        val v = param.clamp(value)
        return when (param) {
            SSAO_RADIUS -> copy(ssaoRadius = v)
            SSAO_INTENSITY -> copy(ssaoIntensity = v)
            BLOOM_INTENSITY -> copy(bloomIntensity = v)
            BLOOM_THRESHOLD -> copy(bloomThreshold = v)
            TONEMAPPING_EXPOSURE -> copy(tonemappingExposure = v)
            GAMMA_VALUE -> copy(gammaValue = v)
            FXAA_STRENGTH -> copy(fxaaStrength = v)
            else -> throw IllegalArgumentException("$param is a toggle")
        }
    }

    /** A copy with [param] taken from [source] (either kind). */
    fun withValueOf(param: PostProcessParam, source: PostProcessProfile): PostProcessProfile =
        if (param.isToggle) with(param, source.getBoolean(param)) else with(param, source.getFloat(param))

    /** True when [param] has the same value here and in [other]. */
    fun sameValue(param: PostProcessParam, other: PostProcessProfile): Boolean =
        if (param.isToggle) getBoolean(param) == other.getBoolean(param) else getFloat(param) == other.getFloat(param)

    /** A copy with every float value clamped to its param's range (a hand-edited file may hold anything). */
    fun clamped(): PostProcessProfile = PostProcessParam.entries.filterNot { it.isToggle }
        .fold(this) { profile, p -> profile.with(p, profile.getFloat(p)) }

    /** Writes every value into [out] (the pass's resolved state); SSR steps are left alone. */
    fun writeTo(out: PostProcessSettings) {
        out.ssaoEnabled = ssaoEnabled
        out.ssaoRadius = ssaoRadius
        out.ssaoIntensity = ssaoIntensity
        out.bloomEnabled = bloomEnabled
        out.bloomIntensity = bloomIntensity
        out.bloomThreshold = bloomThreshold
        out.tonemappingEnabled = tonemappingEnabled
        out.acesExposure = tonemappingExposure
        out.gammaCorrectionEnabled = gammaEnabled
        out.gammaValue = gammaValue
        out.fxaaEnabled = fxaaEnabled
        out.fxaaStrength = fxaaStrength
    }

    /** Writes the value of [param] into [out]. */
    fun writeParam(param: PostProcessParam, out: PostProcessSettings) {
        when (param) {
            SSAO_ENABLED -> out.ssaoEnabled = ssaoEnabled
            SSAO_RADIUS -> out.ssaoRadius = ssaoRadius
            SSAO_INTENSITY -> out.ssaoIntensity = ssaoIntensity
            BLOOM_ENABLED -> out.bloomEnabled = bloomEnabled
            BLOOM_INTENSITY -> out.bloomIntensity = bloomIntensity
            BLOOM_THRESHOLD -> out.bloomThreshold = bloomThreshold
            TONEMAPPING_ENABLED -> out.tonemappingEnabled = tonemappingEnabled
            TONEMAPPING_EXPOSURE -> out.acesExposure = tonemappingExposure
            GAMMA_ENABLED -> out.gammaCorrectionEnabled = gammaEnabled
            GAMMA_VALUE -> out.gammaValue = gammaValue
            FXAA_ENABLED -> out.fxaaEnabled = fxaaEnabled
            FXAA_STRENGTH -> out.fxaaStrength = fxaaStrength
        }
    }

    companion object {
        val DEFAULT = PostProcessProfile()

        /** The profile holding [settings]' values (tools and tests that configure the stack as settings). */
        fun from(settings: PostProcessSettings): PostProcessProfile = PostProcessProfile(
            ssaoEnabled = settings.ssaoEnabled,
            ssaoRadius = settings.ssaoRadius,
            ssaoIntensity = settings.ssaoIntensity,
            bloomEnabled = settings.bloomEnabled,
            bloomIntensity = settings.bloomIntensity,
            bloomThreshold = settings.bloomThreshold,
            tonemappingEnabled = settings.tonemappingEnabled,
            tonemappingExposure = settings.acesExposure,
            gammaEnabled = settings.gammaCorrectionEnabled,
            gammaValue = settings.gammaValue,
            fxaaEnabled = settings.fxaaEnabled,
            fxaaStrength = settings.fxaaStrength,
        )
    }
}
