package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostEffect

/**
 * The panel, the inspector, the clamps and the scene overrides all iterate [entries], so a new parameter is one entry
 * here plus one [PostProcessProfile] field.
 */
enum class PostProcessParam(
    val effect: PostEffect,
    val isToggle: Boolean,
    val min: Float = 0f,
    val max: Float = 1f,
    /** The effect's on/off switch ([toggleOf]); other toggles of an effect are plain settings. */
    val isStageToggle: Boolean = isToggle,
) {
    SSAO_ENABLED(PostEffect.SSAO, isToggle = true),
    SSAO_RADIUS(PostEffect.SSAO, isToggle = false, min = 0f, max = 8f),
    SSAO_INTENSITY(PostEffect.SSAO, isToggle = false, min = 0f, max = 1f),
    BLOOM_ENABLED(PostEffect.BLOOM, isToggle = true),
    BLOOM_INTENSITY(PostEffect.BLOOM, isToggle = false, min = 0f, max = 5f),
    BLOOM_THRESHOLD(PostEffect.BLOOM, isToggle = false, min = 0f, max = 10f),
    TONEMAPPING_ENABLED(PostEffect.TONEMAPPING, isToggle = true),
    TONEMAPPING_EXPOSURE(PostEffect.TONEMAPPING, isToggle = false, min = 0.01f, max = 16f),

    /** The scene shaders' own curve (ToneCurve), not a post stage: on = ACES fitted, off = Reinhard. */
    SCENE_FILMIC_CURVE(PostEffect.TONEMAPPING, isToggle = true, isStageToggle = false),
    SCENE_EXPOSURE(PostEffect.TONEMAPPING, isToggle = false, min = 0.125f, max = 8f),
    GAMMA_ENABLED(PostEffect.GAMMA_CORRECTION, isToggle = true),
    GAMMA_VALUE(PostEffect.GAMMA_CORRECTION, isToggle = false, min = 1f, max = 3f),
    FXAA_ENABLED(PostEffect.FXAA, isToggle = true),
    FXAA_STRENGTH(PostEffect.FXAA, isToggle = false, min = 0f, max = 1f);

    /** Its tooltip is `<key>.tooltip`. */
    val labelKey: String get() = "lbl.post_process.param.${name.lowercase()}"

    fun clamp(value: Float): Float = value.coerceIn(min, max)

    companion object {
        fun toggleOf(effect: PostEffect): PostProcessParam = entries.first { it.effect == effect && it.isStageToggle }

        /** Toggle first, in declaration order. */
        fun of(effect: PostEffect): List<PostProcessParam> = BY_EFFECT.getValue(effect)

        private val BY_EFFECT: Map<PostEffect, List<PostProcessParam>> =
            PostEffect.entries.associateWith { e -> entries.filter { it.effect == e } }
    }
}
