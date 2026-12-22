package com.pafoid.skate.engine.render.rhi

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows

class Texture3DDescTest {
    private val volume = TextureDesc(TextureType.TEXTURE_3D, PixelFormat.RGBA8, 32, 32, depth = 32)

    @Test
    fun TextureDesc_3D_KeepsItsDepth() {
        assertEquals(32, volume.depth)
        assertEquals(1, volume.layers)
    }

    private fun desc(
        type: TextureType,
        format: PixelFormat = PixelFormat.RGBA8,
        layers: Int = 1,
        mips: Int = 1,
        depth: Int = 1,
    ): TextureDesc {
        val size = if (format == PixelFormat.R8) 4 else 8
        return TextureDesc(type, format, size, size, layers, mips, depth = depth)
    }

    @Test
    fun TextureDesc_DepthOnA2DTexture_IsRefused() {
        assertThrows<IllegalArgumentException> { desc(TextureType.TEXTURE_2D, depth = 4) }
        assertThrows<IllegalArgumentException> { desc(TextureType.TEXTURE_2D_ARRAY, layers = 2, depth = 4) }
    }

    @Test
    fun TextureDesc_3DWithLayers_IsRefused() {
        assertThrows<IllegalArgumentException> { desc(TextureType.TEXTURE_3D, layers = 2, depth = 8) }
    }

    @Test
    fun TextureDesc_3DMipChain_CountsTheDepth() {
        assertEquals(6, TextureDesc.fullMipChain(4, 4, 32))
        assertDoesNotThrow { TextureDesc(TextureType.TEXTURE_3D, PixelFormat.R8, 4, 4, mipLevels = 6, depth = 32) }
        assertThrows<IllegalArgumentException> { desc(TextureType.TEXTURE_3D, PixelFormat.R8, mips = 7, depth = 32) }
    }

    @Test
    fun TextureDesc_3DBlocks_AreRefused() {
        assertThrows<IllegalArgumentException> {
            TextureDesc(TextureType.TEXTURE_3D, PixelFormat.RGBA8, 8, 8, depth = 8, blocks = BlockFormat.ASTC_4X4)
        }
    }

    @Test
    fun Caps_Without3D_RefuseA3DTexture_AndNameTheFlag() {
        val caps = RhiCaps("GL ES 3.0", "phone", "3.0", 4096, 256, 1f, false)
        assertFalse(caps.texture3D)
        val e = assertThrows<IllegalArgumentException> { caps.requireSupported(volume) }
        assertTrue("texture3D" in e.message.orEmpty(), e.message)
        assertDoesNotThrow { caps.requireSupported(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 8, 8)) }
    }

    @Test
    fun Caps_With3D_AcceptA3DTexture() {
        val caps = RhiCaps("OpenGL 3.3 core", "desktop", "3.3", 4096, 256, 1f, true, texture3D = true)
        assertDoesNotThrow { caps.requireSupported(volume) }
    }

    @Test
    fun Caps_RequireSupported_StillRefusesUnknownBlocks() {
        val caps = RhiCaps("OpenGL 3.3 core", "desktop", "3.3", 4096, 256, 1f, true, texture3D = true)
        val desc = TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 8, 8, blocks = BlockFormat.ETC2_RGB8)
        assertThrows<IllegalArgumentException> { caps.requireSupported(desc) }
    }
}
