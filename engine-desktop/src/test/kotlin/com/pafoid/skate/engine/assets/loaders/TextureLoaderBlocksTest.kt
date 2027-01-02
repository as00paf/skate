package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.Ktx2
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.decode.FakeImageDecoder
import com.pafoid.skate.engine.assets.loading.AssetUpload
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.TextureCompression
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.render.rhi.BlockCompression
import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class TextureLoaderBlocksTest {
    @TempDir
    lateinit var dir: File

    private val all = setOf(BlockFormat.ASTC_4X4, BlockFormat.ETC2_RGB8, BlockFormat.ETC2_RGBA8)
    private val etc2 = setOf(BlockFormat.ETC2_RGB8, BlockFormat.ETC2_RGBA8)

    private val initialQuality = TextureQualitySettings.level

    @AfterEach
    fun restoreQuality() {
        TextureQualitySettings.level = initialQuality
    }

    /** A 16x8 opaque checker cooked beside a (missing or present) `grid.png`, both formats, full mip chain. */
    private fun cooked(srgb: Boolean = false, alpha: Boolean = false, keepImage: Boolean = false): String {
        val rgba = ByteArray(16 * 8 * 4) { i -> if (i % 4 == 3) (if (alpha && i < 64) 0 else -1) else if ((i / 4) % 2 == 0) -1 else 0 }
        val path = File(dir, "grid.png").path
        TextureCooker.cookAll(rgba, 16, 8, TextureImportSettings(srgb = srgb)).forEach { (format, bytes) ->
            File(TextureCooker.cookedPath(path, format)).writeBytes(bytes)
        }
        if (keepImage) File("src/main/resources/textures/lightbulb.png").copyTo(File(path))
        return path
    }

    @Test
    fun AstcDevice_UploadsEveryCookedAstcLevelAsItIs() {
        val device = BlockFormatRhiDevice(all)
        val loader = TextureLoader { device }
        val path = cooked(srgb = true)

        val data = loader.decodeFromFile(path, forUpload = true)
        assertNotNull(data.blocks)
        assertEquals(0, data.pixels.capacity(), "no RGBA8 pixels are decoded")
        val texture = loader.upload(data)

        val rhi = device.textures.single()
        val levels = Ktx2.decode(File("$path.ktx2").readBytes()).levels
        assertEquals(BlockFormat.ASTC_4X4, rhi.desc.blocks)
        assertEquals(PixelFormat.SRGBA8, rhi.desc.format, "the cooked file says sRGB")
        assertEquals(16 to 8, rhi.desc.width to rhi.desc.height)
        assertEquals(levels.size, rhi.desc.mipLevels)
        assertEquals(levels.mapIndexed { i, l -> i to l.size }, rhi.blockUploads)
        assertTrue(rhi.inner.uploads.isEmpty(), "no RGBA8 upload")
        assertFalse(rhi.inner.mipsGenerated, "the cooked mips are used")
        assertEquals(Filter.LINEAR_MIPMAP_LINEAR, rhi.desc.sampler.minFilter)
        assertSame(rhi, texture.rhi)
        assertEquals(16 to 8, texture.width to texture.height)
    }

    @Test
    fun CookedLevelsUploadedInSteps_FollowTheTextureQuality() {
        val device = BlockFormatRhiDevice(all)
        val loader = TextureLoader { device }
        TextureQualitySettings.level = TextureQualityLevel.LOW
        val data = loader.decodeFromFile(cooked(), forUpload = true)
        AssetUpload { with(loader) { uploadInSteps(data) } }.finish()

        val rhi = device.textures.single()
        assertEquals(rhi.desc.mipLevels, rhi.blockUploads.size)
        assertEquals(Filter.NEAREST_MIPMAP_LINEAR, rhi.sampler.minFilter)
        TextureQualitySettings.level = TextureQualityLevel.HIGH
        TextureQualitySettings.applyChanges(device)
        assertEquals(Filter.LINEAR_MIPMAP_LINEAR, rhi.sampler.minFilter)
        assertEquals(TextureQualityLevel.HIGH.maxAnisotropy, rhi.sampler.anisotropy)
    }

    @Test
    fun Etc2OnlyDevice_PicksTheEtc2File() {
        val device = BlockFormatRhiDevice(etc2)
        val loader = TextureLoader { device }
        loader.upload(loader.decodeFromFile(cooked(), forUpload = true))
        assertEquals(BlockFormat.ETC2_RGB8, device.textures.single().desc.blocks, "opaque image: RGB8")
        assertEquals(PixelFormat.RGBA8, device.textures.single().desc.format)
    }

    @Test
    fun Etc2WithAlpha_IsRgba8Blocks() {
        val device = BlockFormatRhiDevice(etc2)
        val loader = TextureLoader { device }
        loader.upload(loader.decodeFromFile(cooked(alpha = true), forUpload = true))
        assertEquals(BlockFormat.ETC2_RGBA8, device.textures.single().desc.blocks)
    }

    @Test
    fun BlockDevice_PrefersTheCookedFileOverAPresentImage() {
        val device = BlockFormatRhiDevice(all)
        val loader = TextureLoader { device }
        val data = loader.decodeFromFile(cooked(keepImage = true), forUpload = true)
        assertEquals(16 to 8, data.width to data.height, "the cooked grid, not the image beside it")
        assertNotNull(data.blocks)
        loader.discard(data)
    }

    @Test
    fun CpuReaders_AlwaysGetRgba8() {
        val loader = TextureLoader { BlockFormatRhiDevice(all) }
        val data = loader.decodeFromFile(cooked())
        assertNull(data.blocks)
        assertEquals(16 * 8 * 4, data.pixels.remaining())
        loader.discard(data)
    }

    @Test
    fun FlippedLoad_DecodesToRgba8() {
        val loader = TextureLoader { BlockFormatRhiDevice(all) }
        val data = loader.decodeFromFile(cooked(), flipOnLoad = true, forUpload = true)
        assertNull(data.blocks, "blocks cannot be flipped")
        loader.discard(data)
    }

    @Test
    fun DesktopDevice_KeepsTheRgba8Path() {
        val device = FakeRhiDevice()
        val loader = TextureLoader { device }
        loader.upload(loader.decodeFromFile(cooked(), forUpload = true))
        val rhi = device.textures.single()
        assertNull(rhi.desc.blocks)
        assertEquals(PixelFormat.RGBA8, rhi.desc.format)
        assertEquals(listOf(0 to 0), rhi.uploads)
        assertTrue(rhi.mipsGenerated)
    }

    @Test
    fun InMemoryAstc_OnAnEtc2OnlyDevice_FallsBackToRgba8() {
        val device = BlockFormatRhiDevice(etc2)
        val loader = TextureLoader { device }
        val bytes = File("${cooked()}.ktx2").readBytes()
        loader.loadFromBuffer(ByteBuffer.allocateDirect(bytes.size).put(bytes).flip())
        val rhi = device.textures.single()
        assertNull(rhi.desc.blocks)
        assertEquals(listOf(0 to 0), rhi.inner.uploads)
    }

    @Test
    fun InMemoryEtc2_OnAnEtc2Device_UploadsBlocks() {
        val device = BlockFormatRhiDevice(etc2)
        val loader = TextureLoader { device }
        val bytes = File(TextureCooker.cookedPath(cooked(), TextureCooker.Format.ETC2)).readBytes()
        loader.loadFromBuffer(ByteBuffer.allocateDirect(bytes.size).put(bytes).flip())
        assertEquals(BlockFormat.ETC2_RGB8, device.textures.single().desc.blocks)
        assertEquals(Ktx2.decode(bytes).levels.size, device.textures.single().blockUploads.size)
    }

    @Test
    fun Replace_SwapsBlocksInPlace() {
        val device = BlockFormatRhiDevice(all)
        val loader = TextureLoader { device }
        val path = cooked()
        val texture = loader.upload(loader.decodeFromFile(path, forUpload = true))
        loader.replace(texture, loader.decodeFromFile(path, forUpload = true))
        assertTrue(device.textures.first().inner.closed)
        assertSame(device.textures.last(), texture.rhi)
    }

    /** A 16x8 image with the COMPRESSED setting, decoded by [images]. */
    private fun compressedImage(
        images: FakeImageDecoder,
        device: BlockFormatRhiDevice,
    ): Pair<TextureLoader, TextureData> {
        val file = File(dir, "paint.png").apply { writeBytes(byteArrayOf(1)) }
        val settings = TextureImportSettings(srgb = true, compression = TextureCompression.COMPRESSED)
        AssetMeta.write(file, settings.applyTo(AssetMeta(guid = AssetId.generate(), importer = "texture")))
        val loader = TextureLoader({ images }) { device }
        return loader to loader.decodeFromFile(file.path, forUpload = true)
    }

    @Test
    fun CompressedTexture_IsEncodedByTheDecode_AndItsUploadOnlySendsTheBlocks() {
        val images = FakeImageDecoder(16, 8)
        val device = BlockFormatRhiDevice(blockCompression = true)
        val (loader, data) = compressedImage(images, device)
        val levels = BlockCompression.encodeLevels(ByteArray(16 * 8 * 4) { 7 }, 16, 8, 5, srgb = true)
        assertEquals(levels.map { it.toList() }, data.blocks?.levels?.map { it.toList() })
        assertEquals(1, images.freed.size, "the pixels are freed once encoded")

        AssetUpload { with(loader) { uploadInSteps(data) } }.finish()
        loader.upload(data)

        assertEquals(2, device.textures.size)
        for (rhi in device.textures) {
            assertEquals(PixelFormat.COMPRESSED_SRGBA, rhi.desc.format)
            assertEquals(levels.mapIndexed { i, l -> i to l.size }, rhi.blockUploads)
            assertTrue(rhi.inner.uploads.isEmpty() && rhi.inner.regions.isEmpty(), "no pixels for the device to encode")
            assertFalse(rhi.inner.mipsGenerated)
        }
        assertEquals(1, images.freed.size)
    }

    @Test
    fun CompressedTexture_OnADeviceWithoutBlockCompression_IsUploadedUncompressed() {
        val device = BlockFormatRhiDevice()
        val (loader, data) = compressedImage(FakeImageDecoder(16, 8), device)
        loader.upload(data)
        val rhi = device.textures.single()
        assertEquals(PixelFormat.SRGBA8, rhi.desc.format)
        assertEquals(listOf(0 to 0), rhi.inner.uploads)
        assertTrue(rhi.inner.mipsGenerated)
    }
}
