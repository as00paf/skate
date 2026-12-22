package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.GradientTargets
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiReadback
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.assertAsyncReadbackOfGradients
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.lwjgl.glfw.GLFW.GLFW_CLIENT_API
import org.lwjgl.glfw.GLFW.GLFW_NO_API
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwPollEvents
import org.lwjgl.glfw.GLFW.glfwWindowHint
import java.nio.ByteBuffer

@GpuTest
class VulkanAsyncReadbackGpuTest {
    private val whole = IntRect(0, 0, GradientTargets.WIDTH, GradientTargets.HEIGHT)

    private fun withDevice(window: Long = 0L, test: (VulkanDevice) -> Unit) {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        val errors = VkCore.validationErrors.get()
        val warnings = VkCore.validationWarnings.get()
        val created = runCatching { VulkanDevice.create(window, validation = true) }
        assumeTrue(created.isSuccess, "no Vulkan driver")
        created.getOrThrow().use { device ->
            assertTrue(device.validation, "VK_LAYER_KHRONOS_validation is not installed: see docs/testing/VK-01.md")
            test(device)
        }
        assertEquals(errors, VkCore.validationErrors.get(), "validation errors (see the skate.rhi.vulkan log)")
        assertEquals(warnings, VkCore.validationWarnings.get(), "validation warnings (see the skate.rhi.vulkan log)")
    }

    private fun withGradient(test: (VulkanDevice, GradientTargets, RhiRenderTarget) -> Unit) = withDevice { device ->
        GradientTargets(device, listOf(PixelFormat.RGBA8)).use { test(device, it, it.targets.single().first) }
    }

    private fun VulkanDevice.pixels(target: RhiRenderTarget?, area: IntRect = whole): ByteArray {
        val out = ByteBuffer.allocateDirect(area.width * area.height * 4)
        readPixels(target, 0, area, PixelFormat.RGBA8, out)
        return ByteArray(out.capacity()) { out.get(it) }
    }

    private fun VulkanDevice.start(target: RhiRenderTarget?, area: IntRect = whole) =
        readPixelsAsync(target, 0, area, PixelFormat.RGBA8)

    private fun RhiReadback.bytes(): ByteArray {
        val out = ByteBuffer.allocateDirect(size)
        read(out)
        return ByteArray(size) { out.get(it) }
    }

    private fun VulkanDevice.clearFrame(target: RhiRenderTarget) {
        beginFrame()
        commandList().beginPass(target, clear = ClearValues(floatArrayOf(1f, 0f, 1f, 1f), null))
        commandList().endPass()
        endFrame()
    }

    @Test
    fun AsyncReadback_EqualsReadPixels_WhateverIsDrawnNext() = withDevice(test = ::assertAsyncReadbackOfGradients)

    @Test
    fun AsyncReadback_BecomesReadyByItself_AfterItsFrame_WithoutSubmittingOrWaiting() =
        withGradient { device, gradients, target ->
            gradients.draw()
            val expected = device.pixels(target)
            device.beginFrame()
            val submitted = device.core.submissions.submitted
            val readback = device.start(target)
            assertEquals(submitted, device.core.submissions.submitted, "the copy travels with the frame")
            assertFalse(readback.isReady, "the frame is still being recorded")

            val texture = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 1, 1))
            texture.upload(0, 0, ByteBuffer.allocateDirect(4))
            assertFalse(readback.isReady, "an upload's own submission is not the frame's")
            device.endFrame()

            val deadline = System.nanoTime() + 5_000_000_000L
            while (!readback.isReady && System.nanoTime() < deadline) Thread.sleep(1)
            assertTrue(readback.isReady)
            device.clearFrame(target)
            assertArrayEquals(expected, readback.bytes())
            assertArrayEquals(expected, readback.bytes(), "it can be read again")
            texture.close()
        }

    @Test
    fun AsyncReadback_ReadInItsOwnFrame_KeepsTheFrameOpen() = withGradient { device, gradients, target ->
        device.beginFrame()
        gradients.record(target)
        val pixels = device.start(target).use { it.bytes() }
        assertTrue(pixels.toSet().size > 8, "the draw recorded before it is in the readback")
        val unsubmitted = device.start(target)
        device.commandList().beginPass(target, clear = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), null))
        assertThrows<IllegalStateException> { device.start(target) }
        assertThrows<IllegalStateException> { unsubmitted.bytes() }
        device.commandList().endPass()
        device.endFrame()
        assertArrayEquals(pixels, unsubmitted.bytes())
        assertEquals(setOf<Byte>(0), device.pixels(target).toSet())
    }

    @Test
    fun AsyncReadback_ClosedUnread_ReturnsItsBuffer_OnceTheGpuIsDone() = withGradient { device, gradients, target ->
        gradients.draw()
        val before = device.resources.allocator.liveAllocations
        device.beginFrame()
        val unread = device.start(target)
        unread.close()
        unread.close()
        assertTrue(unread.isReady)
        assertThrows<IllegalStateException> { unread.read(ByteBuffer.allocateDirect(unread.size)) }
        assertEquals(0, device.readbacks.freeBuffers, "the GPU has yet to write it")
        device.endFrame()
        repeat(12) {
            device.beginFrame()
            device.start(target).close()
            device.endFrame()
        }
        device.pixels(target)
        val kept = device.resources.allocator.liveAllocations - before
        assertEquals(device.readbacks.freeBuffers, kept)
        assertTrue(kept <= device.framesInFlight + 1, "$kept buffers for 13 readbacks")
    }

    @Test
    fun AsyncReadback_TargetClosedOrResizedBeforeTheFrameEnds_StillReads() = withGradient { device, gradients, target ->
        gradients.draw()
        val expected = device.pixels(target)
        device.beginFrame()
        val readback = device.start(target)
        target.resize(8, 8)
        device.endFrame()
        assertArrayEquals(expected, readback.bytes())
        readback.close()
    }

    @Test
    fun AsyncReadback_BadRequests_AreRefused() = withGradient { device, _, target ->
        assertThrows<IllegalArgumentException> { device.start(target, IntRect(1, 0, whole.width, 1)) }
        assertThrows<IllegalArgumentException> { device.readPixelsAsync(target, 0, whole, PixelFormat.DEPTH32F) }
        assertThrows<IllegalArgumentException> { device.readPixelsAsync(target, 0, whole, PixelFormat.RGBA16F) }
        val readback = device.start(target)
        assertThrows<IllegalArgumentException> { readback.read(ByteBuffer.allocateDirect(readback.size - 1)) }
        assertThrows<IllegalStateException> { device.start(null) }
    }

    @Test
    fun AsyncReadback_DeviceDestroyed_ClosesTheOnesInFlight() {
        val pending = ArrayList<RhiReadback>()
        withDevice { device ->
            val gradients = GradientTargets(device, listOf(PixelFormat.RGBA8))
            val target = gradients.targets.single().first
            gradients.draw()
            pending += device.start(target)
            device.beginFrame()
            pending += device.start(target)
        }
        for (readback in pending) {
            assertTrue(readback.isReady)
            assertThrows<IllegalStateException> { readback.read(ByteBuffer.allocateDirect(readback.size)) }
            readback.close()
        }
    }

    @Test
    fun AsyncReadback_DeviceLost_SaysSo_AndCloses() = withGradient { device, gradients, target ->
        gradients.draw()
        device.beginFrame()
        val readback = device.start(target)
        device.core.deviceLost = true
        assertTrue(readback.isReady)
        val error = assertThrows<IllegalStateException> { readback.read(ByteBuffer.allocateDirect(readback.size)) }
        assertTrue("lost" in error.message.orEmpty(), error.message)
        readback.close()
    }

    @Test
    fun AsyncReadback_OfTheBackBuffer_EqualsReadPixels() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN && glfwInit(), "Vulkan is opt-in and needs GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
        val window = glfwCreateWindow(320, 200, "readback", 0, 0)
        check(window != 0L) { "no window" }
        try {
            withDevice(window) { device ->
                GradientTargets(device, emptyList()).use { gradients ->
                    glfwPollEvents()
                    device.beginFrame()
                    gradients.record(null)
                    val area = IntRect(3, 2, 30, 17)
                    val expected = device.pixels(null, area)
                    val readback = device.start(null, area)
                    device.endFrame()
                    assertTrue(expected.toSet().size > 8)
                    assertArrayEquals(expected, readback.bytes())
                }
            }
        } finally {
            glfwDestroyWindow(window)
        }
    }
}
