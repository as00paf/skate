package com.pafoid.skate.android.game

import com.pafoid.skate.engine.core.DebrisSettings
import com.pafoid.skate.engine.gameplay.DebugDrawSettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.MobileQualityTier
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.settings.toLevel

/**
 * The project's graphics settings under the mobile quality tier: each tier field caps the project's value, so a
 * project set lower keeps its own. Apply before `Engine.start`, because the renderer reads MSAA when it creates the
 * scene frame buffer.
 */
object MobileGraphics {
    /** The tier the Android player runs with; its measurements are in docs/android.md. */
    val TIER: MobileQualityTier = MobileQualityTier.DEFAULT

    /**
     * Local shadow faces redrawn per frame when only their casters moved: a point light's six faces take three frames.
     * Redrawing all of them every frame cost the Showcase about 15 ms of CPU and GPU on a Pixel 8 Pro.
     */
    const val LOCAL_SHADOW_UPDATES_PER_FRAME = 2

    fun resolve(project: Project, tier: MobileQualityTier = TIER): MobileQualityTier.Resolved = tier.resolve(
        projectQuality = PostProcessQuality.fromGraphicsQuality(project.graphicsQuality.name),
        projectShadow = project.shadowQuality.toLevel(),
        projectMsaaSamples = project.msaaSamples.coerceIn(0, 8),
        projectLodErrorScale = project.lodErrorScale?.let(GraphicsSettings::sanitizeLodScale),
        projectLodBias = project.lodBias?.let(GraphicsSettings::sanitizeLodBias),
    )

    /**
     * Writes the engine-wide settings and returns what it wrote. Textures keep the project's level; debris follows
     * the tier's terrain quality, as both are world-density budgets.
     */
    fun apply(
        project: Project,
        tier: MobileQualityTier = TIER,
        postConfig: PostProcessConfig = PostProcessConfig.shared,
    ): MobileQualityTier.Resolved {
        val resolved = resolve(project, tier)
        MobileQualityTier.apply(resolved, postConfig)
        DebrisSettings.applyQuality(resolved.terrainQuality.name)
        ShadowSettings.localUpdatesPerFrame = LOCAL_SHADOW_UPDATES_PER_FRAME
        DebugDrawSettings.enabled = false
        TextureQualitySettings.apply(TextureQualityLevel.fromName(project.textureQuality.name), emptyList())
        return resolved
    }
}
