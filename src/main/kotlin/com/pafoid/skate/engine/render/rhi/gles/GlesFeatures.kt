package com.pafoid.skate.engine.render.rhi.gles

/**
 * What the context offers beyond GL ES 3.0. Without the extensions, depth clamp moves into the vertex shader, float
 * textures sample NEAREST and GPU timings read n/a. The defaults describe GL ES 3.2, where float color buffers are core.
 */
data class GlesFeatures(
    val depthClamp: Boolean,
    val timerQueries: Boolean,
    val anisotropy: Boolean,
    /** OES_texture_float_linear: 32-bit float textures can be filtered. */
    val floatLinear: Boolean,
    /** ASTC 4x4 blocks; ETC2 is core since GL ES 3.0. */
    val astc: Boolean = false,
    /** GL ES 3.2: shaders are translated to `#version 320 es`, else to `300 es`. */
    val es32: Boolean = true,
    /** RGBA16F, R11F_G11F_B10F and RGBA32F can be rendered to (EXT_color_buffer_float, core in 3.2). */
    val colorBufferFloat: Boolean = true,
    /** RGBA16F can be rendered to (EXT_color_buffer_half_float, or [colorBufferFloat]). */
    val colorBufferHalfFloat: Boolean = true,
    /** R11F_G11F_B10F can be rendered to (APPLE_color_buffer_packed_float, or [colorBufferFloat]). */
    val packedFloatTarget: Boolean = true,
) {
    companion object {
        const val DEPTH_CLAMP = "GL_EXT_depth_clamp"
        const val TIMER_QUERY = "GL_EXT_disjoint_timer_query"
        const val ANISOTROPY = "GL_EXT_texture_filter_anisotropic"
        const val FLOAT_LINEAR = "GL_OES_texture_float_linear"
        /** Also the name that turns ASTC off through `withoutExtensions`. */
        const val ASTC_LDR = "GL_KHR_texture_compression_astc_ldr"
        const val COLOR_BUFFER_FLOAT = "GL_EXT_color_buffer_float"
        const val COLOR_BUFFER_HALF_FLOAT = "GL_EXT_color_buffer_half_float"
        const val PACKED_FLOAT_TARGET = "GL_APPLE_color_buffer_packed_float"

        val NONE = GlesFeatures(depthClamp = false, timerQueries = false, anisotropy = false, floatLinear = false)

        /** [astc]: the device listed and accepted ASTC 4x4 (GlesDevice probes it; the extension list is not enough). */
        fun of(extensions: Set<String>, astc: Boolean = false, es32: Boolean = true): GlesFeatures {
            // On 3.2 float color buffers are core; a 3.0 context needs the extension
            val float = es32 || COLOR_BUFFER_FLOAT in extensions
            return GlesFeatures(
                depthClamp = DEPTH_CLAMP in extensions,
                timerQueries = TIMER_QUERY in extensions,
                anisotropy = ANISOTROPY in extensions,
                floatLinear = FLOAT_LINEAR in extensions,
                astc = astc,
                es32 = es32,
                colorBufferFloat = float,
                colorBufferHalfFloat = float || COLOR_BUFFER_HALF_FLOAT in extensions,
                packedFloatTarget = float || PACKED_FLOAT_TARGET in extensions,
            )
        }
    }
}

/** Parses e.g. `OpenGL ES 3.2 NVIDIA 555.85`; null when absent. */
fun parseGlesVersion(version: String): Pair<Int, Int>? =
    Regex("""OpenGL ES (\d+)\.(\d+)""").find(version)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
