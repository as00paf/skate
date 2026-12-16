package com.pafoid.skate.engine.render.material

import kotlin.math.pow

/**
 * sRGB transfer functions, mirrored by `srgb.glsl`. Authored colours (material base colour, emissive) and colour
 * textures hold sRGB; the shaders light linear values.
 */
object Srgb {
    fun toLinear(c: Float): Float {
        val v = maxOf(c, 0f)
        return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    }

    fun toSrgb(c: Float): Float {
        val v = maxOf(c, 0f)
        return if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
    }
}
