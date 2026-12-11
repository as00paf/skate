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
) {
    companion object {
        const val DEPTH_CLAMP = "GL_EXT_depth_clamp"
        const val TIMER_QUERY = "GL_EXT_disjoint_timer_query"
        const val ANISOTROPY = "GL_EXT_texture_filter_anisotropic"
        const val FLOAT_LINEAR = "GL_OES_texture_float_linear"

        val NONE = GlesFeatures(depthClamp = false, timerQueries = false, anisotropy = false, floatLinear = false)

        fun of(extensions: Set<String>) = GlesFeatures(
            depthClamp = DEPTH_CLAMP in extensions,
            timerQueries = TIMER_QUERY in extensions,
            anisotropy = ANISOTROPY in extensions,
            floatLinear = FLOAT_LINEAR in extensions,
        )
    }
}

/** Parses e.g. `OpenGL ES 3.2 NVIDIA 555.85`; null when absent. */
fun parseGlesVersion(version: String): Pair<Int, Int>? =
    Regex("""OpenGL ES (\d+)\.(\d+)""").find(version)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
