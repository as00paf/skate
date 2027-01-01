package com.pafoid.skate.android.game

import com.pafoid.skate.engine.core.DebrisSettings
import com.pafoid.skate.engine.gameplay.DebugDrawSettings
import com.pafoid.skate.engine.physics3d.cloth.ClothSettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.MobileQualityTier
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.settings.ShadowQuality
import com.pafoid.skate.engine.settings.TextureQuality
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MobileGraphicsTest {
    private val shadow = ShadowSettings.quality
    private val localUpdates = ShadowSettings.localUpdatesPerFrame
    private val debugDraw = DebugDrawSettings.enabled
    private val msaa = MsaaSettings.samples
    private val lodScale = LodSettings.pixelErrorScale
    private val lodBias = LodSettings.bias
    private val texture = TextureQualitySettings.level
    private val cloth = ClothSettings.quality
    private val rings = TerrainStreamingSettings.rings

    @After
    fun restore() {
        ShadowSettings.quality = shadow
        ShadowSettings.localUpdatesPerFrame = localUpdates
        DebugDrawSettings.enabled = debugDraw
        MsaaSettings.samples = msaa
        LodSettings.pixelErrorScale = lodScale
        LodSettings.bias = lodBias
        TextureQualitySettings.level = texture
        ClothSettings.quality = cloth
        DebrisSettings.applyQuality(null)
        TerrainStreamingSettings.rings = rings
    }

    private fun project(
        quality: GraphicsQuality = GraphicsQuality.HIGH,
        shadow: ShadowQuality = ShadowQuality.MEDIUM,
        msaa: Int = 4,
        lodErrorScale: Float? = null,
        lodBias: Int? = null,
    ) = Project(name = "p", projectPath = "p", defaultScene = "", scenesPath = emptyList()).apply {
        graphicsQuality = quality
        shadowQuality = shadow
        msaaSamples = msaa
        this.lodErrorScale = lodErrorScale
        this.lodBias = lodBias
        textureQuality = TextureQuality.MEDIUM
    }

    @Test
    fun theDefaultTier_capsAHighProject_toOneCascadeNoMsaaMediumPostAndLowTerrain() {
        val resolved = MobileGraphics.resolve(project())

        assertEquals(ShadowQualityLevel.LOW, resolved.shadow)
        assertEquals(0, resolved.msaaSamples)
        assertEquals(PostProcessQuality.MEDIUM, resolved.postProcess)
        assertEquals(PostProcessQuality.LOW, resolved.terrainQuality)
        assertEquals(2f, resolved.lodErrorScale)
        assertNull(resolved.lodBias)
    }

    @Test
    fun theProjectsShadowSetting_isTheOneCapped_notItsGraphicsQuality() {
        val tier = MobileQualityTier(maxShadow = ShadowQualityLevel.HIGH)

        val resolved = MobileGraphics.resolve(project(quality = GraphicsQuality.ULTRA, shadow = ShadowQuality.MEDIUM), tier)

        assertEquals(ShadowQualityLevel.MEDIUM, resolved.shadow)
    }

    @Test
    fun aProjectBelowTheTier_keepsItsOwnValues() {
        val resolved = MobileGraphics.resolve(project(quality = GraphicsQuality.LOW, msaa = 0, lodErrorScale = 3f, lodBias = 1))

        assertEquals(PostProcessQuality.LOW, resolved.postProcess)
        assertEquals(0, resolved.msaaSamples)
        assertEquals(3f, resolved.lodErrorScale)
        assertEquals(1, resolved.lodBias)
    }

    @Test
    fun outOfRangeProjectValues_areSanitisedFirst() {
        val tier = MobileQualityTier(maxMsaaSamples = 16)

        val resolved = MobileGraphics.resolve(project(msaa = 32, lodErrorScale = Float.NaN, lodBias = 99), tier)

        assertEquals(8, resolved.msaaSamples)
        assertEquals(2f, resolved.lodErrorScale)
        assertEquals(4, resolved.lodBias)
    }

    @Test
    fun apply_writesTheEngineSettings_andKeepsALowerTextureLevel() {
        val config = PostProcessConfig()
        MsaaSettings.samples = 4

        val project = project(GraphicsQuality.LOW, lodBias = 2).apply { textureQuality = TextureQuality.LOW }
        val resolved = MobileGraphics.apply(project, postConfig = config)

        assertEquals(ShadowQualityLevel.LOW, ShadowSettings.quality)
        assertEquals(0, MsaaSettings.samples)
        assertEquals(PostProcessQuality.LOW, config.quality)
        assertEquals(resolved.lodErrorScale, LodSettings.pixelErrorScale)
        assertEquals(2, LodSettings.bias)
        assertEquals(TextureQualityLevel.LOW, TextureQualitySettings.level)
        assertEquals(GraphicsQuality.LOW, ClothSettings.quality)
        assertEquals(DebrisSettings.budgetFor("LOW"), DebrisSettings.maxActiveDebris)
        assertEquals(MobileGraphics.LOCAL_SHADOW_UPDATES_PER_FRAME, ShadowSettings.localUpdatesPerFrame)
        assertEquals(false, DebugDrawSettings.enabled)
    }
}
