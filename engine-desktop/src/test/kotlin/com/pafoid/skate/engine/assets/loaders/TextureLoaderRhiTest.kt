package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.decode.DecodedImage
import com.pafoid.skate.engine.assets.decode.FakeImageDecoder
import com.pafoid.skate.engine.assets.loading.AssetUpload
import com.pafoid.skate.engine.assets.meta.TextureCompression
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Paths

class TextureLoaderRhiTest {
    private val device = FakeRhiDevice()
    private val loader = TextureLoader { device }
    private val png = Paths.get("src/main/resources/textures/lightbulb.png").toAbsolutePath().toString()

    private val initialQuality = TextureQualitySettings.level

    @AfterEach
    fun restoreQuality() {
        TextureQualitySettings.level = initialQuality
    }

    @Test
    fun Upload_IsAMipmappedRepeatingRgba8Texture() {
        val texture = loader.upload(loader.decodeFromFile(png))
        val rhi = device.textures.single()
        assertSame(rhi, texture.rhi)
        assertEquals(rhi.nativeHandle.toInt(), texture.texId)
        assertEquals(TextureType.TEXTURE_2D, rhi.desc.type)
        assertEquals(PixelFormat.RGBA8, rhi.desc.format)
        assertEquals(texture.width to texture.height, rhi.desc.width to rhi.desc.height)
        assertEquals(TextureDesc.fullMipChain(texture.width, texture.height), rhi.desc.mipLevels)
        assertEquals(listOf(0 to 0), rhi.uploads)
        assertTrue(rhi.mipsGenerated)
        assertEquals(Filter.LINEAR_MIPMAP_LINEAR, rhi.sampler.minFilter)
        assertEquals(Wrap.REPEAT, rhi.sampler.wrap)
        assertEquals(png, texture.filePath, "the resolved path is kept as given (AST-09 resolves it before)")
    }

    @Test
    fun UploadInSteps_SendsEveryRowOnce_ThenBuildsTheMips() {
        val pixels = ByteBuffer.allocateDirect(1024 * 1100 * 4)
        val images = FakeImageDecoder()
        val data = TextureData(DecodedImage(1024, 1100, 4, pixels), false, png)
        val upload = AssetUpload { with(TextureLoader({ images }) { device }) { uploadInSteps(data) } }

        var steps = 1
        while (!upload.step()) steps++
        val rhi = device.textures.single()

        assertEquals(listOf(0 to 512, 512 to 512, 1024 to 76), rhi.regions.map { it[1] to it[3] })
        assertEquals(4, steps)
        assertTrue(rhi.mipsGenerated)
        assertSame(rhi, upload.finish().rhi)
        assertSame(pixels, images.freed.single())
    }

    private fun sliced(rows: Int): TextureData {
        val image = DecodedImage(1024, 1100, 4, ByteBuffer.allocateDirect(1024 * rows * 4))
        return TextureData(image, false, png)
    }

    @Test
    fun UploadInSteps_FollowsTheTextureQuality_LikeAWholeUpload() {
        val loader = TextureLoader({ FakeImageDecoder() }) { device }
        TextureQualitySettings.level = TextureQualityLevel.LOW
        val whole = loader.upload(sliced(1100)).rhi
        val stepped = AssetUpload { with(loader) { uploadInSteps(sliced(1100)) } }.finish().rhi
        assertEquals(Filter.NEAREST_MIPMAP_LINEAR, stepped?.sampler?.minFilter)
        assertEquals(whole?.sampler, stepped?.sampler)

        TextureQualitySettings.level = TextureQualityLevel.HIGH
        TextureQualitySettings.applyChanges(device)
        assertEquals(16f, stepped?.sampler?.anisotropy)
        assertEquals(whole?.sampler, stepped?.sampler)
    }

    @Test
    fun AFailedUploadInSteps_IsClosed_AndNoLongerFollowsTheQuality() {
        val loader = TextureLoader({ FakeImageDecoder() }) { device }
        TextureQualitySettings.level = TextureQualityLevel.HIGH
        val upload = AssetUpload { with(loader) { uploadInSteps(sliced(rows = 600)) } }
        assertThrows<IndexOutOfBoundsException> { upload.finish() }
        val rhi = device.textures.single()
        val last = rhi.sampler

        TextureQualitySettings.level = TextureQualityLevel.LOW
        TextureQualitySettings.applyChanges(device)
        assertTrue(rhi.closed)
        assertEquals(last, rhi.sampler)
    }

    @Test
    fun Desc_PicksTheFormatFromSrgbAndCompression() {
        fun format(srgb: Boolean, c: TextureCompression) =
            TextureLoader.desc(4, 4, TextureImportSettings(srgb = srgb, compression = c)).format
        assertEquals(PixelFormat.RGBA8, format(false, TextureCompression.NONE))
        assertEquals(PixelFormat.SRGBA8, format(true, TextureCompression.NONE))
        assertEquals(PixelFormat.COMPRESSED_RGBA, format(false, TextureCompression.COMPRESSED))
        assertEquals(PixelFormat.COMPRESSED_SRGBA, format(true, TextureCompression.COMPRESSED))
    }

    @Test
    fun Replace_ClosesTheOldTextureAndKeepsTheObject() {
        val texture = loader.upload(loader.decodeFromFile(png))
        val old = device.textures.single()
        loader.replace(texture, loader.decodeFromFile(png))
        assertTrue(old.closed)
        assertSame(device.textures.last(), texture.rhi)
        loader.delete(texture)
        assertTrue(device.textures.last().closed)
        assertNull(texture.rhi)
        assertEquals(-1, texture.texId)
    }

    @Test
    fun UndecodableFile_Throws_SoGetTextureFallsBackToTheDefault() {
        assertThrows<IllegalStateException> { loader.loadFromFile(File("does/not/exist.png").absolutePath) }
        assertTrue(device.textures.isEmpty())
    }
}
