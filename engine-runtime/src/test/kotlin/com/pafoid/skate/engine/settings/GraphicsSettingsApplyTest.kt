package com.pafoid.skate.engine.settings

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.ui.GameSettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GraphicsSettingsApplyTest {

    private val initialMsaa = MsaaSettings.samples
    private val initialShadow = ShadowSettings.quality
    private val initialTexture = TextureQualitySettings.level
    private val initialPostQuality = PostProcessConfig.shared.quality

    @AfterEach
    fun restore() {
        MsaaSettings.samples = initialMsaa
        ShadowSettings.quality = initialShadow
        TextureQualitySettings.level = initialTexture
        PostProcessConfig.shared.quality = initialPostQuality
    }

    @Test
    fun `applyToEngine sets the post-processing quality cap`() {
        GraphicsSettings(quality = GraphicsQuality.LOW).applyToEngine()
        assertEquals(PostProcessQuality.LOW, PostProcessConfig.shared.quality)
        GraphicsSettings(quality = GraphicsQuality.ULTRA).applyToEngine()
        assertEquals(PostProcessQuality.ULTRA, PostProcessConfig.shared.quality)
    }

    @Test
    fun `applyToEngine sets all engine static settings`() {
        GraphicsSettings(
            quality = GraphicsQuality.HIGH,
            msaa = 8,
            shadowQuality = ShadowQuality.HIGH,
            textureQuality = TextureQuality.HIGH
        ).applyToEngine()

        assertEquals(8, MsaaSettings.samples)
        assertEquals(ShadowQualityLevel.HIGH, ShadowSettings.quality)
        assertEquals(TextureQualityLevel.HIGH, TextureQualitySettings.level)
    }

    @Test
    fun `an exported game takes the project's own shadow quality, not its graphics quality's`() {
        val project = Project(name = "P", projectPath = "P", defaultScene = "", scenesPath = emptyList()).apply {
            graphicsQuality = GraphicsQuality.ULTRA
            shadowQuality = ShadowQuality.LOW
            textureQuality = TextureQuality.MEDIUM
            msaaSamples = 2
            lodBias = 1
        }
        assertEquals(project.graphicsSettings(), project.graphicsSettings(GameSettings()))

        val player =
            GameSettings(graphicsQuality = "LOW", msaaSamples = 8, shadowQuality = "high", textureQuality = "?")
        val expected = project.graphicsSettings()
            .copy(quality = GraphicsQuality.LOW, msaa = 8, shadowQuality = ShadowQuality.HIGH)
        assertEquals(expected, project.graphicsSettings(player), "an unknown name keeps the project's")
    }

    private fun samples(project: Project, player: GameSettings? = null): Int {
        (if (player == null) project.graphicsSettings() else project.graphicsSettings(player)).applyToEngine()
        return MsaaSettings.samples
    }

    @Test
    fun `MSAA follows the quality until the project or the player sets a number`() {
        val project = Project(name = "P", projectPath = "P", defaultScene = "", scenesPath = emptyList())
        assertEquals(2, samples(project), "a new project")
        val levels = GraphicsQuality.entries.associateWith { samples(project.copy(graphicsQuality = it)) }
        val expected = mapOf(
            GraphicsQuality.LOW to 0,
            GraphicsQuality.MEDIUM to 0,
            GraphicsQuality.HIGH to 2,
            GraphicsQuality.ULTRA to 4,
        )
        assertEquals(expected, levels)
        val chosen = GraphicsQuality.entries.associateWith { samples(project, GameSettings(graphicsQuality = it.name)) }
        assertEquals(expected, chosen, "the player's quality")

        val own = project.copy(msaaSamples = 8)
        assertEquals(8, samples(own))
        assertEquals(8, samples(own, GameSettings(graphicsQuality = "LOW")), "the project's number stays")
        assertEquals(0, samples(project.copy(graphicsQuality = GraphicsQuality.ULTRA, msaaSamples = 0)))
        assertEquals(4, samples(project, GameSettings(graphicsQuality = "LOW", msaaSamples = 4)))
        assertEquals(2, samples(own, GameSettings(msaaSamples = 2)), "the player's number wins")
    }

    @Test
    fun `LOD overrides are clamped, and an empty one follows the quality`() {
        try {
            GraphicsSettings(lodErrorScale = 100f, lodBias = -9).applyToEngine()
            val clamped = LodSettings.Values(LodSettings.MAX_SCALE, GraphicsSettings.MIN_LOD_BIAS)
            assertEquals(clamped, LodSettings.current())
            GraphicsSettings(GraphicsQuality.LOW, lodErrorScale = 0.5f).applyToEngine()
            val tier = GraphicsSettings.lodDefaults(GraphicsQuality.LOW)
            assertEquals(LodSettings.Values(0.5f, tier.bias), LodSettings.current())
        } finally {
            LodSettings.reset()
        }
    }

    @Test
    fun `applyToEngine clamps MSAA to 0-8 range`() {
        GraphicsSettings(msaa = 16).applyToEngine()
        assertEquals(8, MsaaSettings.samples)

        GraphicsSettings(msaa = -4).applyToEngine()
        assertEquals(0, MsaaSettings.samples)
    }

    @Test
    fun `applyToEngine with LOW quality still sets shadow and texture`() {
        GraphicsSettings(
            quality = GraphicsQuality.LOW,
            msaa = 2,
            shadowQuality = ShadowQuality.LOW,
            textureQuality = TextureQuality.LOW
        ).applyToEngine()

        assertEquals(2, MsaaSettings.samples)
        assertEquals(ShadowQualityLevel.LOW, ShadowSettings.quality)
        assertEquals(TextureQualityLevel.LOW, TextureQualitySettings.level)
    }
}
