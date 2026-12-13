package com.pafoid.skate.engine.render.rhi.gles

/**
 * Extensions beyond GL ES 3.2 core. Without them, depth clamp moves into the vertex shader, float textures sample
 * NEAREST and GPU timings read n/a.
 */
data class GlesFeatures(
    val depthClamp: Boolean,
    val timerQueries: Boolean,
    val anisotropy: Boolean,
    /** OES_texture_float_linear: 32-bit float textures can be filtered. */
    val floatLinear: Boolean,
    /** ASTC 4x4 blocks; ETC2 is core since GL ES 3.0. */
    val astc: Boolean = false,
) {
    companion object {
        const val DEPTH_CLAMP = "GL_EXT_depth_clamp"
        const val TIMER_QUERY = "GL_EXT_disjoint_timer_query"
        const val ANISOTROPY = "GL_EXT_texture_filter_anisotropic"
        const val FLOAT_LINEAR = "GL_OES_texture_float_linear"
        /** Also the name that turns ASTC off through `withoutExtensions`. */
        const val ASTC_LDR = "GL_KHR_texture_compression_astc_ldr"

        val NONE = GlesFeatures(depthClamp = false, timerQueries = false, anisotropy = false, floatLinear = false)

        /** [astc]: the device listed and accepted ASTC 4x4 (GlesDevice probes it; the extension list is not enough). */
        fun of(extensions: Set<String>, astc: Boolean = false) = GlesFeatures(
            depthClamp = DEPTH_CLAMP in extensions,
            timerQueries = TIMER_QUERY in extensions,
            anisotropy = ANISOTROPY in extensions,
            floatLinear = FLOAT_LINEAR in extensions,
            astc = astc,
        )
    }
}

/** Parses e.g. `OpenGL ES 3.2 NVIDIA 555.85`; null when absent. */
fun parseGlesVersion(version: String): Pair<Int, Int>? =
    Regex("""OpenGL ES (\d+)\.(\d+)""").find(version)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
