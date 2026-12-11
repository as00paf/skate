package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.IntRect

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** VK-05 texture-orientation convention: GL-ordered targets, top-first back buffer. */
class VkOrientationTest {
    @Test
    fun Viewport_TargetsAreNotFlipped() {
        assertArrayEquals(floatArrayOf(10f, 20f, 300f, 200f), VkOrientation.viewport(10, 20, 300, 200, 720, topFirst = false))
    }

    @Test
    fun Viewport_BackBufferIsFlipped() {
        // Same as the REN-13 flipped viewport: origin at the GL top edge, negative height
        assertArrayEquals(ClipSpace.flippedViewport(10, 20, 300, 200, 720), VkOrientation.viewport(10, 20, 300, 200, 720, topFirst = true))
        assertArrayEquals(floatArrayOf(10f, 700f, 300f, -200f), VkOrientation.viewport(10, 20, 300, 200, 720, topFirst = true))
    }

    @Test
    fun RectOffset_ScissorAndReadback() {
        assertArrayEquals(intArrayOf(5, 40), VkOrientation.rectOffset(5, 40, 100, 720, topFirst = false))
        assertArrayEquals(intArrayOf(5, 580), VkOrientation.rectOffset(5, 40, 100, 720, topFirst = true))
        // Matches the REN-13 scissor conversion for the back buffer
        assertEquals(ClipSpace.scissor(5, 40, 50, 100, 720)[1], VkOrientation.rectOffset(5, 40, 100, 720, topFirst = true)[1])
    }

    @Test
    fun FrontFace_ClockwiseInGlOrderedTargets() {
        assertFalse(VkOrientation.frontFaceCounterClockwise(topFirst = false))
        assertTrue(VkOrientation.frontFaceCounterClockwise(topFirst = true))
    }

    @Test
    fun BlitOffsets_TargetToTargetCopiesRowsAsTheyAre() {
        val o = VkOrientation.blitOffsets(0, 0, 640, 360, 360, false, 0, 0, 640, 360, 360, false)
        // GL top row y=360 maps to y=360, bottom row 0 to 0: no mirror
        assertArrayEquals(intArrayOf(0, 360, 640, 0, 0, 360, 640, 0), o)
    }

    @Test
    fun BlitOffsets_TargetToBackBufferMirrorsRows() {
        val o = VkOrientation.blitOffsets(0, 0, 640, 360, 360, false, 0, 0, 1280, 720, 720, true)
        // GL top row of the target (y=360) lands on the back buffer's first row (0)
        assertArrayEquals(intArrayOf(0, 360, 640, 0, 0, 0, 1280, 720), o)
    }

    @Test
    fun BlitOffsets_SubRects() {
        val o = VkOrientation.blitOffsets(10, 20, 100, 50, 200, false, 30, 40, 100, 50, 300, true)
        assertArrayEquals(intArrayOf(10, 70, 110, 20, 30, 210, 130, 260), o)
    }

    @Test
    fun ReadRow_GlOrderOut() {
        assertEquals(0, VkOrientation.readRow(0, 10, topFirst = false))
        assertEquals(9, VkOrientation.readRow(0, 10, topFirst = true))
        assertEquals(0, VkOrientation.readRow(9, 10, topFirst = true))
    }

    @Test
    fun DepthCopyRegion_WholeTargetsCopyAsStored() {
        val r = VkOrientation.depthCopyRegion(null, 640, 360, null, 640, 360)
        assertArrayEquals(intArrayOf(0, 0, 0, 0, 640, 360), r)
    }

    @Test
    fun DepthCopyRegion_SubRectsKeepGlRows() {
        val r = VkOrientation.depthCopyRegion(IntRect(10, 20, 100, 50), 200, 100, IntRect(30, 40, 100, 50), 300, 300)
        assertArrayEquals(intArrayOf(10, 20, 30, 40, 100, 50), r)
    }

    @Test
    fun DepthCopyRegion_RejectsScalingAndOutOfBounds() {
        assertThrows<IllegalArgumentException> { VkOrientation.depthCopyRegion(null, 640, 360, null, 320, 180) }
        assertThrows<IllegalArgumentException> { VkOrientation.depthCopyRegion(IntRect(600, 0, 100, 10), 640, 360, null, 100, 10) }
    }

    @Test
    fun ClipBlit_InsideTheDestination_IsUnchanged() {
        val out = IntArray(8)
        assertTrue(VkOrientation.clipBlit(0, 0, 640, 360, 10, 20, 1280, 720, 1920, 1080, out))
        assertArrayEquals(intArrayOf(0, 0, 640, 360, 10, 20, 1280, 720), out)
    }

    @Test
    fun ClipBlit_PastTheDestination_DropsTheMatchingSource() {
        // VK-07: a 1280 x 720 rect onto a 960 x 540 swapchain keeps GL's mapping: the source's left 3/4 lands
        val out = IntArray(8)
        assertTrue(VkOrientation.clipBlit(0, 0, 1280, 720, 0, 0, 1280, 720, 960, 540, out))
        assertArrayEquals(intArrayOf(0, 0, 960, 540, 0, 0, 960, 540), out)
        // Scaled 2x and off the left/bottom edges
        assertTrue(VkOrientation.clipBlit(0, 0, 100, 100, -50, -20, 200, 200, 400, 400, out))
        assertArrayEquals(intArrayOf(25, 10, 75, 90, 0, 0, 150, 180), out)
    }

    @Test
    fun ClipBlit_NothingLeft_IsFalse() {
        assertFalse(VkOrientation.clipBlit(0, 0, 10, 10, 500, 0, 10, 10, 400, 400))
        assertFalse(VkOrientation.clipBlit(0, 0, 0, 10, 0, 0, 10, 10, 400, 400))
    }
}
