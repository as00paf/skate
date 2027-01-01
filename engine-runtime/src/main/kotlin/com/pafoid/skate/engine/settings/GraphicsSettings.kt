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
import com.pafoid.skate.engine.ui.GameSettings
import kotlinx.serialization.Serializable

@Serializable
data class GraphicsSettings(
    val quality: GraphicsQuality = GraphicsQuality.HIGH,
    /** Null follows [quality]. */
    val msaa: Int? = null,
    val shadowQuality: ShadowQuality = ShadowQuality.MEDIUM,
    val textureQuality: TextureQuality = TextureQuality.HIGH,
    /** Null follows [quality]. */
    val lodErrorScale: Float? = null,
    /** Null follows [quality]. */
    val lodBias: Int? = null,
) {
    val shadowQualityLevel: ShadowQualityLevel get() = shadowQuality.toLevel()

    /** What the scene is drawn with: [msaa], else the default of [quality]. */
    val msaaSamples: Int get() = msaa?.coerceIn(0, MAX_MSAA_SAMPLES) ?: msaaDefault(quality)

    val postProcessQuality: PostProcessQuality get() = PostProcessQuality.fromGraphicsQuality(quality.name)

    val textureQualityLevel: TextureQualityLevel get() = textureQuality.toLevel()

    /** The renderer picks the new tiers up on its next frame. */
    fun applyToEngine() {
        ShadowSettings.quality = shadowQualityLevel
        MsaaSettings.samples = msaaSamples
        TextureQualitySettings.level = textureQualityLevel
        PostProcessConfig.shared.quality = postProcessQuality
        TerrainStreamingSettings.applyQuality(quality.name)
        DebrisSettings.applyQuality(quality.name)
        LodSettings.pixelErrorScale = lodErrorScale?.let(::sanitizeLodScale)
        LodSettings.bias = lodBias?.let(::sanitizeLodBias)
        ClothSettings.quality = quality
    }

    companion object {
        /** Up to two levels finer or four coarser. */
        const val MIN_LOD_BIAS = -2
        const val MAX_LOD_BIAS = 4

        private const val MAX_MSAA_SAMPLES = 8

        /** Low has no anti-aliasing and Medium only FXAA. */
        fun msaaDefault(quality: GraphicsQuality): Int = when (quality) {
            GraphicsQuality.LOW, GraphicsQuality.MEDIUM -> 0
            GraphicsQuality.HIGH -> 2
            GraphicsQuality.ULTRA -> 4
        }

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

/** The exported game's: [player]'s own file wins where it has a known value. */
fun Project.graphicsSettings(player: GameSettings): GraphicsSettings {
    val own = graphicsSettings()
    return own.copy(
        quality = named<GraphicsQuality>(player.graphicsQuality) ?: own.quality,
        msaa = player.msaaSamples ?: own.msaa,
        shadowQuality = named<ShadowQuality>(player.shadowQuality) ?: own.shadowQuality,
        textureQuality = named<TextureQuality>(player.textureQuality) ?: own.textureQuality,
    )
}

private inline fun <reified T : Enum<T>> named(name: String?): T? =
    enumValues<T>().firstOrNull { it.name.equals(name, ignoreCase = true) }
