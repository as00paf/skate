package com.pafoid.skate.engine.assets.loaders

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
        val data = TextureData(1024, 1100, pixels, false, png)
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
