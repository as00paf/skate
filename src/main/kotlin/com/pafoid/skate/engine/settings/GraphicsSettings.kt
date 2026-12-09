package com.pafoid.skate.engine.settings

import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import com.pafoid.skate.engine.core.DebrisSettings
import kotlinx.serialization.Serializable
import com.pafoid.skate.engine.project.Project

@Serializable
data class GraphicsSettings(
    val quality: GraphicsQuality = GraphicsQuality.HIGH,
    val msaa: Int = 4,
    val shadowQuality: ShadowQuality = ShadowQuality.MEDIUM,
    val textureQuality: TextureQuality = TextureQuality.HIGH,
    /** REN-53: terrain and water LOD error scale; null follows [quality]. */
    val lodErrorScale: Float? = null,
    /** REN-53: terrain and water LOD level bias; null follows [quality]. */
    val lodBias: Int? = null,
) {
    /** The engine shadow tier for [shadowQuality]. */
    val shadowQualityLevel: ShadowQualityLevel get() = shadowQuality.toLevel()

    /** The engine post-processing tier for [quality]. */
    val postProcessQuality: PostProcessQuality get() = PostProcessQuality.fromGraphicsQuality(quality.name)

    /** The engine texture quality tier for [textureQuality]. */
    val textureQualityLevel: TextureQualityLevel get() = textureQuality.toLevel()

    /** Pushes these settings to the engine; the renderer picks the new tiers up on its next frame. */
    fun applyToEngine() {
        ShadowSettings.quality = shadowQualityLevel
        MsaaSettings.samples = msaa.coerceIn(0, 8)
        TextureQualitySettings.apply(textureQualityLevel, emptyList())
        // REN-45 / EDT-120: the quality only caps the post-processing stack (switches effects off, sets SSR steps).
        PostProcessConfig.shared.quality = postProcessQuality
        // GUI-19: Low and Medium stream smaller terrain rings; Play's loading screen prefetches the same rings.
        TerrainStreamingSettings.applyQuality(quality.name)
        // ECS-41: shattered props keep fewer live debris pieces on Low and Medium (PHY-29 §7.1).
        DebrisSettings.applyQuality(quality.name)
        // REN-53 / REN-76: terrain and water LOD; null keeps the quality tier's value.
        LodSettings.pixelErrorScale = lodErrorScale?.let(::sanitizeLodScale)
        LodSettings.bias = lodBias?.let(::sanitizeLodBias)
        // ECS-41: shattered props keep fewer live debris pieces on Low and Medium (PHY-29 §7.1).
        DebrisSettings.applyQuality(quality.name)
    }

    companion object {
        /** The bias range the editor offers: up to two levels finer or four coarser. */
        const val MIN_LOD_BIAS = -2
        const val MAX_LOD_BIAS = 4

        fun sanitizeLodScale(scale: Float): Float =
            if (scale.isFinite()) scale.coerceIn(LodSettings.MIN_SCALE, LodSettings.MAX_SCALE) else 1f

        fun sanitizeLodBias(bias: Int): Int = bias.coerceIn(MIN_LOD_BIAS, MAX_LOD_BIAS)

        /** The tier's LOD values for the graphics [quality] (what a null override means). */
        fun lodDefaults(quality: GraphicsQuality): LodSettings.Values =
            LodSettings.defaults(PostProcessQuality.fromGraphicsQuality(quality.name))
    }
}

/** Editor setting -> engine tier, matched by name so the engine never imports editor types. */
fun ShadowQuality.toLevel(): ShadowQualityLevel = ShadowQualityLevel.fromName(name)

/** Engine tier -> editor setting (inverse of [toLevel]). */
fun ShadowQualityLevel.toSetting(): ShadowQuality = ShadowQuality.valueOf(name)

/** The project's graphics settings (REN-30); the editor viewport follows them live. */
fun Project.graphicsSettings(): GraphicsSettings =
    GraphicsSettings(graphicsQuality, msaaSamples, shadowQuality, textureQuality, lodErrorScale, lodBias)
