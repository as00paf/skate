package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.MobileQualityTier
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CloudTiersTest {
    @AfterEach
    fun restore() {
        CloudSettings.maxTier = CloudTier.VOLUMETRIC
    }

    private fun resolve(
        quality: CloudQuality,
        graphics: PostProcessQuality = PostProcessQuality.ULTRA,
        max: CloudTier = CloudTier.VOLUMETRIC,
        volumetric: Boolean = true,
    ) = CloudTiers.resolve(quality, graphics, max, volumetric)

    @Test
    fun Auto_IsFlatOnLow_AndVolumetricAbove() {
        assertEquals(CloudTier.FLAT, resolve(CloudQuality.AUTO, PostProcessQuality.LOW))
        for (q in listOf(PostProcessQuality.MEDIUM, PostProcessQuality.HIGH, PostProcessQuality.ULTRA)) {
            assertEquals(CloudTier.VOLUMETRIC, resolve(CloudQuality.AUTO, q), "$q")
        }
    }

    @Test
    fun Volumetric_FallsBackToFlat_WhenTheDeviceOrPassCannot() {
        assertEquals(CloudTier.FLAT, resolve(CloudQuality.AUTO, PostProcessQuality.HIGH, volumetric = false))
        assertEquals(CloudTier.FLAT, resolve(CloudQuality.VOLUMETRIC, volumetric = false))
    }

    @Test
    fun Overrides_AreCappedByTheEngineCeiling() {
        assertEquals(CloudTier.FLAT, resolve(CloudQuality.VOLUMETRIC, max = CloudTier.FLAT))
        assertEquals(CloudTier.OFF, resolve(CloudQuality.FLAT, max = CloudTier.OFF))
        assertEquals(CloudTier.OFF, resolve(CloudQuality.OFF))
        assertEquals(CloudTier.FLAT, resolve(CloudQuality.FLAT))
    }

    @Test
    fun Component_MissingOrDisabled_IsOff() {
        val disabled = CloudLayerComponent().apply { enabled = false }
        assertEquals(CloudTier.OFF, CloudTiers.resolve(null, PostProcessQuality.HIGH))
        assertEquals(CloudTier.OFF, CloudTiers.resolve(disabled, PostProcessQuality.HIGH))
        assertEquals(CloudTier.FLAT, CloudTiers.resolve(CloudLayerComponent(), PostProcessQuality.HIGH))
    }

    @Test
    fun MobileTier_CapsCloudsAtTheFlatLayer() {
        val resolved = MobileQualityTier.DEFAULT.resolve(PostProcessQuality.ULTRA, ShadowQualityLevel.HIGH, 4)
        assertEquals(CloudTier.FLAT, resolved.clouds)
        CloudSettings.maxTier = resolved.clouds
        val volumetric = CloudLayerComponent(quality = CloudQuality.VOLUMETRIC)
        assertEquals(CloudTier.FLAT, CloudTiers.resolve(volumetric, PostProcessQuality.ULTRA, true))
    }
}
