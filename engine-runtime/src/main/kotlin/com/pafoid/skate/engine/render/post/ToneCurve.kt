package com.pafoid.skate.engine.render.post

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The scene's output transform: exposure, a tone curve, then gamma 2.2 into the LDR scene target. `tone.glsl` mirrors
 * it (meshes, terrain, water, and the IBL decode through [unmap]). [shaderId] is the `uToneCurve` value; ACES is 0 so
 * a shader whose uniforms were never set draws it.
 */
enum class ToneCurve(val shaderId: Int) {
    /** Narkowicz's ACES fit: a toe that keeps shadows dark and a shoulder that rolls highlights off to white. */
    ACES_FITTED(0),

    /** x / (1 + x), the engine's former default: flat, an input of 1 lands at mid grey. */
    REINHARD(1);

    /** Linear scene radiance to a display value (0..1, gamma encoded). */
    fun map(radiance: Float, exposure: Float = 1f): Float {
        val x = maxOf(radiance, 0f) * exposure
        val linear = when (this) {
            ACES_FITTED -> aces(x)
            REINHARD -> x / (x + 1f)
        }
        return linear.pow(1f / GAMMA)
    }

    /** The radiance [map] takes to [display], with the linear output capped at [MAX_LINEAR]. */
    fun unmap(display: Float, exposure: Float = 1f): Float {
        val linear = display.coerceIn(0f, 1f).pow(GAMMA).coerceAtMost(MAX_LINEAR)
        val x = when (this) {
            ACES_FITTED -> acesInverse(linear)
            REINHARD -> linear / (1f - linear)
        }
        return x / exposure
    }

    companion object {
        const val GAMMA = 2.2f
        const val MAX_LINEAR = 0.995f

        /** The curve [filmic] selects (the profile's toggle). */
        fun of(filmic: Boolean): ToneCurve = if (filmic) ACES_FITTED else REINHARD

        /** `uExposureEv`: stops, so 0 (an unset uniform) is an exposure of 1. */
        fun exposureEv(exposure: Float): Float = (ln(maxOf(exposure, MIN_EXPOSURE).toDouble()) / LN2).toFloat()

        fun exposureOf(ev: Float): Float = exp(ev * LN2).toFloat()

        private fun aces(x: Float): Float = ((x * (A * x + B)) / (x * (C * x + D) + E)).coerceIn(0f, 1f)

        private fun acesInverse(y: Float): Float {
            val a = A - C * y
            val b = B - D * y
            return (-b + sqrt(b * b + 4f * a * E * y)) / (2f * a)
        }

        private const val A = 2.51f
        private const val B = 0.03f
        private const val C = 2.43f
        private const val D = 0.59f
        private const val E = 0.14f
        private const val MIN_EXPOSURE = 1e-4f
        private val LN2 = ln(2.0)
    }
}
