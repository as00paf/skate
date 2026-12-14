package com.pafoid.skate.engine.render.renderer.passes

enum class PostEffect(
    val displayName: String,
    val description: String,
) {
    BLOOM("Bloom", "Adds glow to bright areas of the rendered image"),
    TONEMAPPING("Tonemapping", "Applies ACES filmic tonemapping"),
    GAMMA_CORRECTION("Gamma Correction", "Applies linear-to-sRGB gamma correction"),
    FXAA("FXAA", "Applies fast approximate anti-aliasing"),
    SSAO("SSAO", "Applies screen-space ambient occlusion");

    val labelKey: String get() = "lbl.post_process.${name.lowercase()}"

    companion object {

        /**
         * Ambient occlusion first, then bloom, tonemapping, gamma correction and finally anti-aliasing. The single
         * source of truth for the execution order.
         */
        val DEFAULT_PIPELINE: List<PostEffect> = listOf(
            PostEffect.SSAO,
            PostEffect.BLOOM,
            PostEffect.TONEMAPPING,
            PostEffect.GAMMA_CORRECTION,
            PostEffect.FXAA,
        )
    }
}
