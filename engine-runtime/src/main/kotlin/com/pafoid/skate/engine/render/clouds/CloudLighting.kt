package com.pafoid.skate.engine.render.clouds

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow

/** The CPU mirror of the cloud shaders' lighting (`clouds.glsl`): extinction, phase and scattering. */
object CloudLighting {
    fun beer(opticalDepth: Float): Float = exp(-opticalDepth)

    /**
     * [beer] with a floor for the light scattered many times inside the cloud (Wrenninge): a second, weaker octave at
     * a quarter of the depth, so thick clouds stay grey-white instead of turning black.
     */
    fun multiScatterBeer(opticalDepth: Float): Float =
        maxOf(exp(-opticalDepth), MULTI_SCATTER_WEIGHT * exp(-opticalDepth * MULTI_SCATTER_DEPTH))

    /** Darkens the side facing the light where the cloud is thin: the "dark edges, bright centres" of cumulus. */
    fun powder(opticalDepth: Float, strength: Float): Float {
        val p = 1f - exp(-2f * opticalDepth)
        return 1f + (p - 1f) * strength.coerceIn(0f, 1f)
    }

    /** Henyey-Greenstein phase for the cosine [cosTheta] between the view ray and the light direction. */
    fun henyeyGreenstein(cosTheta: Float, g: Float): Float {
        val g2 = g * g
        val denom = (1f + g2 - 2f * g * cosTheta).coerceAtLeast(1e-6f)
        return ((1f - g2) / (4f * PI.toFloat() * denom.toDouble().pow(1.5).toFloat()))
    }

    /**
     * A forward lobe [forward] and a back lobe [back] (both positive), 70/30, times 4π so an isotropic cloud gives 1.
     */
    fun dualPhase(cosTheta: Float, forward: Float, back: Float): Float =
        (0.7f * henyeyGreenstein(cosTheta, forward) + 0.3f * henyeyGreenstein(cosTheta, -back)) * 4f * PI.toFloat()

    /**
     * Light scattered towards the eye by a slab of extinction [sigmaT] and length [ds] lit by [luminance], integrated
     * analytically over the slab (Hillaire, albedo 1): independent of how the slab is split into steps.
     */
    fun scatterStep(luminance: Float, sigmaT: Float, ds: Float): Float = luminance * (1f - exp(-sigmaT * ds))

    /** [scatterStep] marched front to back over [length] in [steps] equal steps: what the eye receives. */
    fun integrate(luminance: Float, sigmaT: Float, length: Float, steps: Int): Float {
        val ds = length / steps
        var transmittance = 1f
        var light = 0f
        repeat(steps) {
            light += transmittance * scatterStep(luminance, sigmaT, ds)
            transmittance *= exp(-sigmaT * ds)
        }
        return light
    }
}

private const val MULTI_SCATTER_WEIGHT = 0.7f
private const val MULTI_SCATTER_DEPTH = 0.25f
