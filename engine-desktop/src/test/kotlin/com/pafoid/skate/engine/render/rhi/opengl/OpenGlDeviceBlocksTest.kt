package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiCaps
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.glcommon.GlApi
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class OpenGlDeviceBlocksTest {
    /** The constructor makes no GL call; [OpenGlDevice.create] reads caps from a live context. */
    private val device = OpenGlDevice(
        mockk<GlApi>(), RhiCaps(OpenGlDevice.BACKEND, "desktop", "3.3", 4096, 256, 16f, true, blockCompression = true),
    )

    @Test
    fun Caps_ListNoBlockFormats() {
        assertTrue(device.caps.blockFormats.isEmpty())
    }

    @Test
    fun CreateTexture_WithBlocks_IsRefusedBeforeAnyGlCall() {
        val desc = TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 8, 8, blocks = BlockFormat.ETC2_RGB8)
        val e = assertThrows<IllegalArgumentException> { device.createTexture(desc) }
        assertTrue("ETC2_RGB8" in e.message.orEmpty(), e.message)
    }
}
