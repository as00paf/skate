package com.pafoid.skate.engine.render.renderer.passes

/**
 * Edge test of `post_fxaa.glsl`, mirrored for tests; the pass uploads these thresholds so both use the same values.
 * FXAA only touches pixels whose 3x3 luma range reaches `max(EDGE_THRESHOLD_MIN, lumaMax * EDGE_THRESHOLD)`, so the
 * rest of the frame stays sharp.
 */
object FxaaEdge {
    /** FXAA "high quality". */
    const val EDGE_THRESHOLD = 1f / 8f

    /**
     * So dark texture grain is left alone: FXAA's "high quality" minimum. Its 1/32 "visible limit" smoothed the grain
     * of dark ground once albedo was lit in linear (darker, with real texture contrast).
     */
    const val EDGE_THRESHOLD_MIN = 1f / 16f

    /** Same weights as the shader. */
    fun luma(r: Float, g: Float, b: Float): Float = 0.299f * r + 0.587f * g + 0.114f * b

    fun isEdge(lumaMin: Float, lumaMax: Float): Boolean =
        lumaMax - lumaMin >= maxOf(EDGE_THRESHOLD_MIN, lumaMax * EDGE_THRESHOLD)

    fun isEdge(neighbourhood: FloatArray): Boolean {
        require(neighbourhood.size == 9) { "a 3x3 neighbourhood has 9 lumas, got ${neighbourhood.size}" }
        return isEdge(neighbourhood.min(), neighbourhood.max())
    }
}
