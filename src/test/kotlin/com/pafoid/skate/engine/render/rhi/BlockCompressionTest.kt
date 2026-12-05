package com.pafoid.skate.engine.render.rhi

import com.pafoid.skate.engine.render.rhi.vulkan.VkTranslate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.vulkan.VK10
import kotlin.math.abs
import kotlin.math.roundToInt

class BlockCompressionTest {
    private fun image(w: Int, h: Int, texel: (Int, Int) -> IntArray) = ByteArray(w * h * 4).also { b ->
        for (y in 0 until h) for (x in 0 until w) texel(x, y).forEachIndexed { c, v -> b[(y * w + x) * 4 + c] = v.toByte() }
    }

    private fun maxError(a: ByteArray, b: ByteArray, channel: Int? = null) =
        a.indices.filter { channel == null || it % 4 == channel }.maxOf { abs((a[it].toInt() and 0xFF) - (b[it].toInt() and 0xFF)) }

    @Test
    fun Size_IsSixteenBytesPerWholeBlock() {
        assertEquals(16, BlockCompression.size(1, 1))
        assertEquals(16 * 4, BlockCompression.size(8, 8))
        assertEquals(16 * 2 * 3, BlockCompression.size(5, 9))
    }

    @Test
    fun Encode_FlatColourRoundTripsWithinRgb565Precision() {
        val flat = image(8, 8) { _, _ -> intArrayOf(200, 100, 50, 255) }
        val decoded = BlockCompression.decode(BlockCompression.encode(flat, 8, 8), 8, 8)
        assertTrue(maxError(flat, decoded, 0) <= 4 && maxError(flat, decoded, 1) <= 2 && maxError(flat, decoded, 2) <= 4)
        assertEquals(0, maxError(flat, decoded, 3))
    }

    @Test
    fun Encode_OpposedChannelGradientStaysClose() {
        // Red rises while blue falls: a bounding-box fit pairs the wrong corners, the principal axis does not
        val w = 16
        val h = 12
        val img = image(w, h) { x, y -> intArrayOf(x * 16, 128, 255 - x * 16, (x + y) * 9) }
        val decoded = BlockCompression.decode(BlockCompression.encode(img, w, h), w, h)
        assertTrue(maxError(img, decoded) <= 12, "BC3 error ${maxError(img, decoded)}")
        assertTrue(maxError(img, decoded, 3) <= 8, "alpha error ${maxError(img, decoded, 3)}")
    }

    @Test
    fun Encode_PartialEdgeBlocksCoverTheImage() {
        val img = image(5, 3) { x, _ -> if (x == 4) intArrayOf(255, 0, 0, 255) else intArrayOf(0, 0, 255, 255) }
        val decoded = BlockCompression.decode(BlockCompression.encode(img, 5, 3), 5, 3)
        assertEquals(5 * 3 * 4, decoded.size)
        assertTrue(maxError(img, decoded) <= 8)
    }

    @Test
    fun Downsample_AveragesAndHalvesEachSide() {
        val img = image(4, 2) { x, _ -> if (x % 2 == 0) intArrayOf(0, 0, 0, 0) else intArrayOf(255, 255, 255, 255) }
        val half = BlockCompression.downsample(img, 4, 2, srgb = false)
        assertEquals(2 * 1 * 4, half.size)
        assertTrue(half.all { abs((it.toInt() and 0xFF) - 128) <= 1 })
        assertEquals(4, BlockCompression.downsample(half, 2, 1, srgb = false).size)
    }

    @Test
    fun Downsample_Srgb_AveragesInLinearLight() {
        val img = image(2, 2) { x, _ -> if (x == 0) intArrayOf(0, 0, 0, 0) else intArrayOf(255, 255, 255, 255) }
        val texel = BlockCompression.downsample(img, 2, 2, srgb = true)
        // Half of linear white is 0.5, which sRGB encodes as ~188; alpha stays a plain average
        assertEquals(188, texel[0].toInt() and 0xFF)
        assertEquals((255 / 2f).roundToInt(), texel[3].toInt() and 0xFF)
    }

    @Test
    fun VulkanImageFormat_CompressedIsBc3OnlyWithBlockCompression() {
        assertEquals(VK10.VK_FORMAT_BC3_UNORM_BLOCK, VkTranslate.imageFormat(PixelFormat.COMPRESSED_RGBA, blockCompression = true))
        assertEquals(VK10.VK_FORMAT_BC3_SRGB_BLOCK, VkTranslate.imageFormat(PixelFormat.COMPRESSED_SRGBA, blockCompression = true))
        assertEquals(VK10.VK_FORMAT_R8G8B8A8_UNORM, VkTranslate.imageFormat(PixelFormat.COMPRESSED_RGBA))
        assertEquals(VK10.VK_FORMAT_R8G8B8A8_SRGB, VkTranslate.imageFormat(PixelFormat.COMPRESSED_SRGBA))
        assertEquals(VK10.VK_FORMAT_R8G8B8A8_SRGB, VkTranslate.imageFormat(PixelFormat.SRGBA8, blockCompression = true))
    }
}
