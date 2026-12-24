package com.pafoid.skate.engine.assets.meta

import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class TextureImportSettingsTest {
    @TempDir
    lateinit var dir: File

    private val pixelArt = TextureImportSettings(srgb = true, filter = TextureFilter.POINT, mipmaps = false, wrap = TextureWrap.CLAMP, compression = TextureCompression.COMPRESSED)

    @Test
    fun Defaults_AreWhatEveryTextureUsedBefore() {
        val defaults = TextureImportSettings()
        assertEquals(SamplerDesc(minFilter = Filter.LINEAR_MIPMAP_LINEAR, magFilter = Filter.LINEAR, wrap = Wrap.REPEAT), defaults.sampler())
        assertEquals(9, defaults.mipLevels(256, 100))
        assertEquals(defaults, TextureImportSettings.from(emptyMap()))
    }

    @Test
    fun Sampler_FollowsFilterMipmapsAndWrap() {
        fun min(filter: TextureFilter, mips: Boolean) = TextureImportSettings(filter = filter, mipmaps = mips).sampler().minFilter
        assertEquals(Filter.NEAREST_MIPMAP_LINEAR, min(TextureFilter.POINT, true))
        assertEquals(Filter.NEAREST, min(TextureFilter.POINT, false))
        assertEquals(Filter.LINEAR, min(TextureFilter.LINEAR, false))
        assertEquals(Filter.NEAREST, TextureImportSettings(filter = TextureFilter.POINT).sampler().magFilter)
        assertEquals(Wrap.CLAMP_TO_EDGE, TextureImportSettings(wrap = TextureWrap.CLAMP).sampler().wrap)
        assertEquals(Wrap.CLAMP_TO_EDGE, TextureImportSettings(wrap = TextureWrap.CLAMP).sampler().wrapV)
        assertEquals(1, TextureImportSettings(mipmaps = false).mipLevels(256, 256))
    }

    @Test
    fun Settings_RoundTripThroughTheSidecar_KeepingTheGuidAndOtherKeys() {
        assertEquals(pixelArt, TextureImportSettings.from(pixelArt.toSettings()))
        val png = File(dir, "a.png").apply { writeBytes(byteArrayOf(1)) }
        val meta = AssetMeta(guid = AssetId.generate(), importer = "texture", settings = mapOf("engine.source" to "Textures/a.png"))
        AssetMeta.write(png, pixelArt.applyTo(meta))

        assertEquals(pixelArt, TextureImportSettings.read(png))
        assertEquals(meta.guid, AssetMeta.read(png).orFail().guid)
        assertEquals("Textures/a.png", AssetMeta.read(png).orFail().settings["engine.source"])
    }

    @Test
    fun BrokenValues_FallBackToTheDefaults() {
        val broken = mapOf(
            TextureImportSettings.SRGB to "maybe", TextureImportSettings.FILTER to "cubic",
            TextureImportSettings.MIPMAPS to "", TextureImportSettings.WRAP to "mirror", TextureImportSettings.COMPRESSION to "bc7",
        )
        assertEquals(TextureImportSettings(), TextureImportSettings.from(broken))
        assertEquals(TextureImportSettings(), TextureImportSettings.forPath(null))
        assertEquals(TextureImportSettings(), TextureImportSettings.forPath(File(dir, "none.png").path))
    }

    @Test
    fun IsTexture_ByExtension() {
        assertTrue(TextureImportSettings.isTexture(File("a/B.PNG")))
        assertTrue(TextureImportSettings.isTexture(File("c.jpg")))
        assertFalse(TextureImportSettings.isTexture(File("c.png.meta")))
        assertFalse(TextureImportSettings.isTexture(File("c.ogg")))
    }

    @Test
    fun Loader_UploadsWithTheSidecarSettings() {
        val png = File(dir, "pixel.png")
        File("src/main/resources/textures/lightbulb.png").copyTo(png)
        AssetMeta.write(png, pixelArt.applyTo(AssetMeta(guid = AssetId.generate())))
        val device = FakeRhiDevice()
        val loader = TextureLoader { device }

        val data = loader.decodeFromFile(png.absolutePath)
        assertEquals(pixelArt, data.settings)
        loader.upload(data)

        val rhi = device.textures.single()
        assertEquals(pixelArt.sampler(), rhi.sampler)
        assertEquals(1, rhi.desc.mipLevels)
        assertFalse(rhi.mipsGenerated, "one level: nothing to generate")
    }

    @Test
    fun CookingSettings_AreOnlySrgbAndMipmaps() {
        val base = TextureImportSettings()
        assertEquals(base.cookingSettings(), base.copy(filter = TextureFilter.POINT, wrap = TextureWrap.CLAMP, compression = TextureCompression.COMPRESSED).cookingSettings())
        assertTrue(base.cookingSettings() != base.copy(srgb = true).cookingSettings())
        assertTrue(base.cookingSettings() != base.copy(mipmaps = false).cookingSettings())
    }
}
