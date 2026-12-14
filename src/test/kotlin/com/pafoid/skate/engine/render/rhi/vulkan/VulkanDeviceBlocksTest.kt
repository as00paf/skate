package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiCaps
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** The real [VulkanDevice.createTexture] on a mocked device: no Vulkan instance, the resource factory is a mock. */
class VulkanDeviceBlocksTest {

    private val resources = mockk<VkResourceFactory>()
    private val device = mockk<VulkanDevice> {
        every { caps } returns RhiCaps("Vulkan", "desktop", "Vulkan 1.3", 16384, 2048, 16f, false, blockCompression = true)
        every { createTexture(any()) } answers { callOriginal() }
    }.also { mock ->
        // The device reads its own final field, not the getter, so a getter stub would not reach it
        VulkanDevice::class.java.getDeclaredField("resources").apply { isAccessible = true }.set(mock, resources)
    }

    private fun desc(blocks: BlockFormat?) = TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 8, 8, blocks = blocks)

    @Test
    fun CreateTexture_RefusesEtc2Blocks_BeforeAnyVulkanCall() {
        assertThrows<IllegalArgumentException> { device.createTexture(desc(BlockFormat.ETC2_RGB8)) }
        verify(exactly = 0) { resources.createTexture(any()) }
    }

    @Test
    fun CreateTexture_PassesAnUncompressedDescToTheResourceFactory() {
        val texture = mockk<RhiTexture>()
        every { resources.createTexture(any()) } returns texture
        assertSame(texture, device.createTexture(desc(null)))
    }
}
