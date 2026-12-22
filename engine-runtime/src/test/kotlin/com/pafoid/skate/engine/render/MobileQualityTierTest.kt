package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.render.clouds.CloudSettings
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessQualityCap
import com.pafoid.skate.engine.render.renderer.passes.PostEffect
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.shadow.ShadowBudget
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.terrain.streaming.StreamingRings
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class MobileQualityTierTest {
    private val tier = MobileQualityTier.DEFAULT

    private var savedShadow = ShadowSettings.quality
    private var savedMsaa = MsaaSettings.samples
    private var savedRings = TerrainStreamingSettings.rings
    private var savedBudget = ShadowSettings.budget

    @BeforeEach
    fun save() {
        savedShadow = ShadowSettings.quality
        savedMsaa = MsaaSettings.samples
        savedRings = TerrainStreamingSettings.rings
        savedBudget = ShadowSettings.budget
    }

    @AfterEach
    fun restore() {
        ShadowSettings.quality = savedShadow
        MsaaSettings.samples = savedMsaa
        TerrainStreamingSettings.rings = savedRings
        ShadowSettings.budget = savedBudget
        LodSettings.reset()
        CloudSettings.maxTier = CloudTier.VOLUMETRIC
    }

    @Test
    fun Apply_CapsCloudsAtTheFlatLayer() {
        MobileQualityTier.apply(tier.resolve(PostProcessQuality.ULTRA, ShadowQualityLevel.HIGH, 0), PostProcessConfig())

        assertEquals(CloudTier.FLAT, CloudSettings.maxTier)
    }

    @Test
    fun ultraProject_IsCappedToTheMobileTier() {
        val r = tier.resolve(PostProcessQuality.ULTRA, ShadowQualityLevel.HIGH, projectMsaaSamples = 8)

        assertEquals(1, r.shadow.cascadeCount, "one shadow cascade")
        assertEquals(0, r.msaaSamples, "no MSAA on the HDR target")
        assertEquals(PostProcessQuality.MEDIUM, r.postProcess)
        assertFalse(PostProcessQualityCap.allows(r.postProcess, PostEffect.SSAO), "no SSAO")
        assertTrue(PostProcessQualityCap.allows(r.postProcess, PostEffect.BLOOM), "bloom stays")
        assertEquals(2f, r.lodErrorScale, "Ultra's 0.75 is raised to the mobile floor")
        assertEquals(PostProcessQuality.LOW, r.terrainQuality)
        assertNull(r.lodBias)
    }

    @Test
    fun mobileShadows_AreSunOnly_OverAShorterDistance_AndApplyWritesThem() {
        val r = tier.resolve(PostProcessQuality.HIGH, ShadowQualityLevel.HIGH, 0)
        assertEquals(0, r.shadowBudget.localLayers(r.shadow), "no spot or point light shadows")
        assertEquals(MobileQualityTier.MOBILE_SHADOW_DISTANCE, r.shadowBudget.distance(50f))
        assertEquals(r.shadow.cascadeResolution, r.shadowBudget.cascadeResolution(r.shadow),
            "the level's resolution stays")

        MobileQualityTier.apply(r, PostProcessConfig())
        assertEquals(MobileQualityTier.MOBILE_SHADOWS, ShadowSettings.budget)
        val desktop = MobileQualityTier(shadowBudget = ShadowBudget.UNLIMITED)
        val resolved = desktop.resolve(PostProcessQuality.HIGH, ShadowQualityLevel.HIGH, 0)
        assertEquals(ShadowBudget.UNLIMITED, resolved.shadowBudget)
    }

    @Test
    fun lowerProjectSettings_AreKept() {
        val r = tier.resolve(PostProcessQuality.LOW, ShadowQualityLevel.LOW, projectMsaaSamples = 0, projectLodErrorScale = 4f, projectLodBias = 2)

        assertEquals(PostProcessQuality.LOW, r.postProcess, "the tier never raises the quality")
        assertEquals(4f, r.lodErrorScale, "a coarser project scale wins")
        assertEquals(2, r.lodBias)
    }

    @Test
    fun brokenOrOutOfRangeLodScale_IsSanitised() {
        assertEquals(2f, tier.resolve(PostProcessQuality.HIGH, ShadowQualityLevel.MEDIUM, 4, projectLodErrorScale = Float.NaN).lodErrorScale)
        assertEquals(LodSettings.MAX_SCALE, tier.resolve(PostProcessQuality.HIGH, ShadowQualityLevel.MEDIUM, 4, projectLodErrorScale = 100f).lodErrorScale)
    }

    @Test
    fun customTier_IsATunable() {
        val tuned = MobileQualityTier(maxShadow = ShadowQualityLevel.MEDIUM, maxMsaaSamples = 2, minLodErrorScale = 1f)
        val r = tuned.resolve(PostProcessQuality.HIGH, ShadowQualityLevel.HIGH, projectMsaaSamples = 4)

        assertEquals(ShadowQualityLevel.MEDIUM, r.shadow)
        assertEquals(2, r.msaaSamples)
        assertEquals(1f, r.lodErrorScale)
        assertEquals(0, MobileQualityTier(maxMsaaSamples = -3).resolve(PostProcessQuality.HIGH, ShadowQualityLevel.HIGH, 4).msaaSamples)
    }

    @Test
    fun ssrSteps_FollowTheCappedPostQuality_UnlessTheTierCapsThem() {
        assertEquals(PostProcessQualityCap.ssrSteps(PostProcessQuality.MEDIUM), tier.resolve(PostProcessQuality.ULTRA,
            ShadowQualityLevel.HIGH, 0).ssrSteps)
        assertEquals(0, tier.resolve(PostProcessQuality.LOW, ShadowQualityLevel.HIGH, 0).ssrSteps)
        val capped = MobileQualityTier(maxSsrSteps = 4)
        assertEquals(4, capped.resolve(PostProcessQuality.HIGH, ShadowQualityLevel.HIGH, 0).ssrSteps)

        val config = PostProcessConfig(quality = PostProcessQuality.HIGH)
        MobileQualityTier.apply(MobileQualityTier(maxSsrSteps = 0).resolve(PostProcessQuality.HIGH,
            ShadowQualityLevel.HIGH, 0), config)
        assertEquals(0, config.ssrSteps, "the config's ceiling holds whatever its quality")
        config.maxSsrSteps = Int.MAX_VALUE
        assertEquals(PostProcessQualityCap.ssrSteps(PostProcessQuality.MEDIUM), config.ssrSteps)
    }

    @Test
    fun apply_WritesTheEngineSettings() {
        val config = PostProcessConfig()
        MobileQualityTier.apply(tier.resolve(PostProcessQuality.HIGH, ShadowQualityLevel.HIGH, projectMsaaSamples = 4, projectLodBias = 1), config)

        assertEquals(ShadowQualityLevel.LOW, ShadowSettings.quality)
        assertEquals(PostProcessQuality.MEDIUM, config.quality)
        assertEquals(0, MsaaSettings.samples)
        assertEquals(LodSettings.Values(2f, 1), LodSettings.current())
        assertEquals(StreamingRings.forQuality("LOW"), TerrainStreamingSettings.rings)
    }
}
