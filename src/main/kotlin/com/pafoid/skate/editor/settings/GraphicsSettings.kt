package com.pafoid.skate.editor.settings

import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import com.pafoid.skate.engine.core.DebrisSettings
import kotlinx.serialization.Serializable
import com.pafoid.skate.editor.project.Project

@Serializable
data class GraphicsSettings(
    val quality: GraphicsQuality = GraphicsQuality.HIGH,
    val msaa: Int = 4,
    val shadowQuality: ShadowQuality = ShadowQuality.MEDIUM,
    val textureQuality: TextureQuality = TextureQuality.HIGH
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
    }
}

/** Editor setting -> engine tier, matched by name so the engine never imports editor types. */
fun ShadowQuality.toLevel(): ShadowQualityLevel = ShadowQualityLevel.fromName(name)

/** Engine tier -> editor setting (inverse of [toLevel]). */
fun ShadowQualityLevel.toSetting(): ShadowQuality = ShadowQuality.valueOf(name)

/** The project's graphics settings (REN-30); the editor viewport follows them live. */
fun Project.graphicsSettings(): GraphicsSettings =
    GraphicsSettings(graphicsQuality, msaaSamples, shadowQuality, textureQuality)
