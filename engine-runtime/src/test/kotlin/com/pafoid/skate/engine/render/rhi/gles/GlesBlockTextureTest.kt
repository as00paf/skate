package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.assets.cooked.Ktx2
import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.ByteBuffer

class GlesBlockTextureTest {
    private val api = FakeGlesApi()
    private val device = GlesDevice.create(api)

    @AfterEach
    fun tearDown() {
        RhiContext.device = null
    }

    private fun direct(bytes: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip()

    private fun level(blocks: BlockFormat, width: Int, height: Int, seed: Int): ByteArray =
        ByteArray(blocks.size(width, height)) { (it * 31 + seed).toByte() }

    private fun desc(blocks: BlockFormat, srgb: Boolean = false, mipLevels: Int = 1) = TextureDesc(
        TextureType.TEXTURE_2D, if (srgb) PixelFormat.SRGBA8 else PixelFormat.RGBA8, 8, 4, mipLevels = mipLevels, blocks = blocks,
    )

    @Test
    fun Caps_Es32_ListsAstcAndEtc2_WithoutAstc_OnlyEtc2() {
        assertEquals(BlockFormat.entries.toSet(), device.caps.blockFormats)
        val etc2Only = GlesDevice.create(FakeGlesApi(), withoutExtensions = setOf(GlesFeatures.ASTC_LDR))
        assertEquals(setOf(BlockFormat.ETC2_RGB8, BlockFormat.ETC2_RGBA8), etc2Only.caps.blockFormats)
    }

    @Test
    fun Caps_AstcListedButRefusedOnUpload_IsEtc2Only_AndTheProbeLeavesNoError() {
        // The Intel Arc desktop GL ES 3.2 driver: lists the ASTC extension and formats, answers GL_INVALID_ENUM on upload
        val api = FakeGlesApi(
            extensions = listOf("GL_OES_texture_compression_astc"),
            refusedFormats = setOf(Gles.COMPRESSED_RGBA_ASTC_4x4, Gles.COMPRESSED_SRGB8_ALPHA8_ASTC_4x4),
        )
        val device = GlesDevice.create(api)
        assertEquals(setOf(BlockFormat.ETC2_RGB8, BlockFormat.ETC2_RGBA8), device.caps.blockFormats)
        assertEquals(Gl.NO_ERROR, api.getError())
        assertEquals(0, api.live("texture"), "the probe texture is deleted")
    }

    @Test
    fun Caps_AstcNotListed_IsEtc2Only() {
        val api = FakeGlesApi(driverFormats = FakeGlesApi.ALL_BLOCK_FORMATS.filterNot { it == Gles.COMPRESSED_SRGB8_ALPHA8_ASTC_4x4 })
        assertEquals(setOf(BlockFormat.ETC2_RGB8, BlockFormat.ETC2_RGBA8), GlesDevice.create(api).caps.blockFormats)
    }

    @Test
    fun InternalFormat_MatchesKtx2_ForEveryCookedFormat() {
        val cooked = mapOf(
            Ktx2.ASTC_4x4_UNORM to (BlockFormat.ASTC_4X4 to false), Ktx2.ASTC_4x4_SRGB to (BlockFormat.ASTC_4X4 to true),
            Ktx2.ETC2_RGB8_UNORM to (BlockFormat.ETC2_RGB8 to false), Ktx2.ETC2_RGB8_SRGB to (BlockFormat.ETC2_RGB8 to true),
            Ktx2.ETC2_RGBA8_UNORM to (BlockFormat.ETC2_RGBA8 to false), Ktx2.ETC2_RGBA8_SRGB to (BlockFormat.ETC2_RGBA8 to true),
        )
        for ((vkFormat, format) in cooked) {
            assertEquals(Ktx2.glInternalFormat(vkFormat), GlesFormats.blocks(format.first, format.second), "vkFormat $vkFormat")
            assertEquals(Ktx2.blockBytes(vkFormat), format.first.blockBytes, "vkFormat $vkFormat")
        }
    }

    @Test
    fun UploadBlocks_EveryLevel_IsCompressedWithItsFormat_AndComesBackAfterContextLoss() {
        val texture = device.createTexture(desc(BlockFormat.ETC2_RGBA8, srgb = true, mipLevels = 4)) as GlesTexture
        val levels = (0 until 4).map { level(BlockFormat.ETC2_RGBA8, maxOf(1, 8 shr it), maxOf(1, 4 shr it), it) }
        levels.forEachIndexed { i, bytes -> texture.uploadBlocks(i, direct(bytes)) }
        fun assertLevels() = levels.forEachIndexed { i, bytes ->
            assertArrayEquals(bytes, api.images[listOf(texture.id, Gl.TEXTURE_2D, i, 0)], "level $i")
            assertEquals(Gles.COMPRESSED_SRGB8_ALPHA8_ETC2_EAC, api.compressedFormats[listOf(texture.id, i)], "level $i")
        }
        assertLevels()
        val old = texture.id
        device.onContextLost()
        api.loseContext()
        device.restore()
        assertNotEquals(old, texture.id)
        assertLevels()
        assertEquals(emptyList<String>(), api.stale)
    }

    @Test
    fun UploadBlocks_ASmallLevel_TakesWholeBlocks() {
        val texture = device.createTexture(desc(BlockFormat.ASTC_4X4, mipLevels = 4))
        // Level 3 of 8x4 is 1x1: still one 16-byte block
        texture.uploadBlocks(3, direct(ByteArray(16)))
        assertThrows<IllegalArgumentException> { texture.uploadBlocks(3, direct(ByteArray(8))) }
        assertThrows<IllegalArgumentException> { texture.uploadBlocks(0, direct(ByteArray(16))) }
    }

    @Test
    fun BlockTexture_RefusesRgbaUploadsAndMips() {
        val texture = device.createTexture(desc(BlockFormat.ETC2_RGB8, mipLevels = 2))
        assertThrows<IllegalArgumentException> { texture.upload(0, 0, direct(ByteArray(8 * 4 * 4))) }
        assertThrows<IllegalArgumentException> { texture.uploadRegion(0, 0, 4, 4, direct(ByteArray(64))) }
        assertThrows<IllegalArgumentException> { texture.generateMips() }
    }

    @Test
    fun AstcTexture_OnADeviceWithoutAstc_IsRefused() {
        val etc2Only = GlesDevice.create(FakeGlesApi(), withoutExtensions = setOf(GlesFeatures.ASTC_LDR))
        assertThrows<IllegalArgumentException> { etc2Only.createTexture(desc(BlockFormat.ASTC_4X4)) }
    }

    @Test
    fun UploadBlocks_OnAnUncompressedTexture_IsRefused() {
        val texture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 4, 4))
        assertThrows<IllegalArgumentException> { texture.uploadBlocks(0, direct(ByteArray(16))) }
    }

    @Test
    fun BlockDesc_OnlyFor2dTextures() {
        assertThrows<IllegalArgumentException> {
            TextureDesc(TextureType.TEXTURE_2D_ARRAY, PixelFormat.RGBA8, 4, 4, layers = 2, blocks = BlockFormat.ETC2_RGB8)
        }
    }
}
