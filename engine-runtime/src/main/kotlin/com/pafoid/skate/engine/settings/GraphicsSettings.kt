package com.pafoid.skate.engine.settings

import com.pafoid.skate.engine.core.DebrisSettings
import com.pafoid.skate.engine.physics3d.cloth.ClothSettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import kotlinx.serialization.Serializable

@Serializable
data class GraphicsSettings(
    val quality: GraphicsQuality = GraphicsQuality.HIGH,
    val msaa: Int = 4,
    val shadowQuality: ShadowQuality = ShadowQuality.MEDIUM,
    val textureQuality: TextureQuality = TextureQuality.HIGH,
    /** Null follows [quality]. */
    val lodErrorScale: Float? = null,
    /** Null follows [quality]. */
    val lodBias: Int? = null,
) {
    val shadowQualityLevel: ShadowQualityLevel get() = shadowQuality.toLevel()

    val postProcessQuality: PostProcessQuality get() = PostProcessQuality.fromGraphicsQuality(quality.name)

    val textureQualityLevel: TextureQualityLevel get() = textureQuality.toLevel()

    /** The renderer picks the new tiers up on its next frame. */
    fun applyToEngine() {
        ShadowSettings.quality = shadowQualityLevel
        MsaaSettings.samples = msaa.coerceIn(0, 8)
        TextureQualitySettings.apply(textureQualityLevel, emptyList())
        // The quality only caps the post-processing stack (switches effects off, sets SSR steps).
        PostProcessConfig.shared.quality = postProcessQuality
        // Play's loading screen prefetches the same rings.
        TerrainStreamingSettings.applyQuality(quality.name)
        // Shattered props keep fewer live debris pieces on Low and Medium.
        DebrisSettings.applyQuality(quality.name)
        // Null keeps the quality tier's value.
        LodSettings.pixelErrorScale = lodErrorScale?.let(::sanitizeLodScale)
        LodSettings.bias = lodBias?.let(::sanitizeLodBias)
        DebrisSettings.applyQuality(quality.name)
        ClothSettings.quality = quality
    }

    companion object {
        /** Up to two levels finer or four coarser. */
        const val MIN_LOD_BIAS = -2
        const val MAX_LOD_BIAS = 4

        fun sanitizeLodScale(scale: Float): Float =
            if (scale.isFinite()) scale.coerceIn(LodSettings.MIN_SCALE, LodSettings.MAX_SCALE) else 1f

        fun sanitizeLodBias(bias: Int): Int = bias.coerceIn(MIN_LOD_BIAS, MAX_LOD_BIAS)

        fun lodDefaults(quality: GraphicsQuality): LodSettings.Values =
            LodSettings.defaults(PostProcessQuality.fromGraphicsQuality(quality.name))
    }
}

/** Matched by name so the engine never imports editor types. */
fun ShadowQuality.toLevel(): ShadowQualityLevel = ShadowQualityLevel.fromName(name)

fun ShadowQualityLevel.toSetting(): ShadowQuality = ShadowQuality.valueOf(name)

fun Project.graphicsSettings(): GraphicsSettings =
    GraphicsSettings(graphicsQuality, msaaSamples, shadowQuality, textureQuality, lodErrorScale, lodBias)
