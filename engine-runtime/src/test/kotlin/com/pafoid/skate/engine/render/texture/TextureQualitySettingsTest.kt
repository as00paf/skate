package com.pafoid.skate.engine.render.texture

import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TextureQualitySettingsTest {
    private val device = FakeRhiDevice()
    private val initialLevel = TextureQualitySettings.level
    private val smooth = SamplerDesc(Filter.LINEAR_MIPMAP_LINEAR, Filter.LINEAR, Wrap.CLAMP_TO_EDGE)

    @AfterEach
    fun restore() {
        TextureQualitySettings.level = initialLevel
    }

    private fun texture(sampler: SamplerDesc): RhiTexture = TextureQualitySettings.createTexture(
        device, TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 64, 64, mipLevels = 7, sampler = sampler),
    )

    @Test
    fun LoadedTextures_TakeANewLevel_OnTheNextFrame_AndComeBack() {
        TextureQualitySettings.level = TextureQualityLevel.HIGH
        val texture = texture(smooth)
        assertEquals(smooth.copy(anisotropy = 16f), texture.sampler, "at once for a new texture")

        TextureQualitySettings.level = TextureQualityLevel.LOW
        assertEquals(16f, texture.sampler.anisotropy, "the setting may change off the render thread")
        TextureQualitySettings.applyChanges(device)
        assertEquals(smooth.copy(minFilter = Filter.NEAREST_MIPMAP_LINEAR), texture.sampler)

        TextureQualitySettings.level = TextureQualityLevel.MEDIUM
        TextureQualitySettings.applyChanges(device)
        assertEquals(smooth.copy(anisotropy = 4f), texture.sampler)
    }

    @Test
    fun PixelArtAndClosedTextures_AreLeftAlone() {
        TextureQualitySettings.level = TextureQualityLevel.HIGH
        val pixelArt = SamplerDesc(Filter.NEAREST_MIPMAP_LINEAR, Filter.NEAREST)
        val point = texture(pixelArt)
        val closed = texture(smooth)
        TextureQualitySettings.close(closed)
        val last = closed.sampler

        TextureQualitySettings.level = TextureQualityLevel.LOW
        TextureQualitySettings.applyChanges(device)
        assertEquals(pixelArt, point.sampler)
        assertEquals(last, closed.sampler)
    }

    @Test
    fun Anisotropy_StaysWithinTheHardware() {
        val high = TextureQualityLevel.HIGH
        assertEquals(8f, TextureQualitySettings.sampler(smooth, high, 8f).anisotropy)
        assertEquals(1f, TextureQualitySettings.sampler(smooth, high, 0f).anisotropy)
    }
}
