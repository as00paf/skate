package com.pafoid.skate.engine.render.rhi.vulkan

import org.lwjgl.system.MemoryStack.stackPush
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VkCommandBuffer
import org.lwjgl.vulkan.VkCommandBufferBeginInfo
import org.lwjgl.vulkan.VkFenceCreateInfo
import org.lwjgl.vulkan.VkSubmitInfo

/**
 * Frames open implicitly: the first command recorded opens one, and [beginFrame] ends a frame still open, since the
 * engine's renderer calls `beginFrame` every frame but nothing calls `endFrame` yet. The back buffer is acquired lazily
 * by the first pass or blit that targets it.
 */
internal class VkFrameLoop(
    private val core: VkCore,
    val swapchain: VkSwapchain?,
    framesInFlight: Int,
    private val uploads: VkRegionUploads,
    private val onSlotReady: (slot: Int) -> Unit,
) : AutoCloseable {
    private val fences = LongArray(framesInFlight) { createFence() }
    private val fenceUsed = BooleanArray(framesInFlight)
    private val commandBuffers = Array(framesInFlight) { core.allocateCommandBuffer() }

    val ring = FrameRing(
        framesInFlight,
        core.submissions,
        isSignaled = { slot ->
            val status = vkGetFenceStatus(core.device, fences[slot])
            if (status == VK_ERROR_DEVICE_LOST) core.deviceLost = true
            status == VK_SUCCESS
        },
        waitFence = { slot -> core.checked(vkWaitForFences(core.device, fences[slot], true, -1L), "vkWaitForFences") },
    )

    val slot: Int get() = ring.slot
    val isOpen: Boolean get() = ring.isOpen

    /** -1: not acquired yet, offscreen device or minimized window. */
    var backbuffer = -1
        private set

    var backbufferLayout = VK_IMAGE_LAYOUT_UNDEFINED

    var backbufferMissing = false
        private set

    private var acquireWaitPending = false

    fun commandBuffer(): VkCommandBuffer {
        if (!ring.isOpen) open()
        return recordingBuffer.also(uploads::finish)
    }

    /** For [VkRegionUploads] alone: it leaves a group of uploads open. */
    val recordingBuffer: VkCommandBuffer get() = commandBuffers[ring.slot]

    fun beginFrame() {
        if (ring.isOpen) endFrame()
        open()
    }

    private fun open() {
        val slot = ring.begin()
        onSlotReady(slot)
        backbuffer = -1
        backbufferLayout = VK_IMAGE_LAYOUT_UNDEFINED
        backbufferMissing = false
        acquireWaitPending = false
        beginRecording(slot)
    }

    private fun beginRecording(slot: Int) = stackPush().use { s ->
        val cmd = commandBuffers[slot]
        vk(vkResetCommandBuffer(cmd, 0), "vkResetCommandBuffer")
        vk(vkBeginCommandBuffer(cmd, VkCommandBufferBeginInfo.calloc(s).`sType$Default`()
            .flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)), "vkBeginCommandBuffer")
        core.submissions.recording = true
    }

    /** -1 without a swapchain or when the window is minimized: callers then skip back buffer work. */
    fun acquireBackbuffer(): Int {
        commandBuffer()
        if (backbuffer >= 0 || backbufferMissing) return backbuffer
        val sc = swapchain
        val index = sc?.acquire(ring.slot) ?: -1
        if (index < 0) {
            backbufferMissing = true
            return -1
        }
        backbuffer = index
        backbufferLayout = VK_IMAGE_LAYOUT_UNDEFINED
        acquireWaitPending = true
        return index
    }

    fun endFrame() {
        if (!ring.isOpen) return
        val slot = ring.slot
        val cmd = commandBuffer()
        val sc = swapchain?.takeIf { backbuffer >= 0 }
        if (sc != null && backbufferLayout != PRESENT_LAYOUT) {
            sc.transition(cmd, backbuffer, backbufferLayout, PRESENT_LAYOUT)
            backbufferLayout = PRESENT_LAYOUT
        }
        vk(vkEndCommandBuffer(cmd), "vkEndCommandBuffer")
        if (fenceUsed[slot]) vk(vkResetFences(core.device, fences[slot]), "vkResetFences")
        submit(cmd, signal = if (sc != null) sc.renderFinished(backbuffer) else VK_NULL_HANDLE, fence = fences[slot])
        fenceUsed[slot] = true
        ring.submitFenced()
        sc?.present(backbuffer)
        backbuffer = -1
        ring.end()
    }

    /** Keeps recording the same frame (same slot, same back buffer) after the wait. */
    fun flushAndWait() {
        if (!ring.isOpen) {
            core.waitIdle()
            return
        }
        val slot = ring.slot
        val cmd = commandBuffer()
        vk(vkEndCommandBuffer(cmd), "vkEndCommandBuffer")
        submit(cmd, signal = VK_NULL_HANDLE, fence = VK_NULL_HANDLE)
        core.submissions.submit()
        core.awaitQueue()
        onSlotReady(slot)
        beginRecording(slot)
    }

    private fun submit(cmd: VkCommandBuffer, signal: Long, fence: Long) = stackPush().use { s ->
        val info = VkSubmitInfo.calloc(s).`sType$Default`().pCommandBuffers(s.pointers(cmd))
        if (acquireWaitPending) {
            val sc = checkNotNull(swapchain) { "an acquired image without a swapchain" }
            info.waitSemaphoreCount(1).pWaitSemaphores(s.longs(sc.imageAvailable[ring.slot]))
                .pWaitDstStageMask(s.ints(VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT or VK_PIPELINE_STAGE_TRANSFER_BIT))
            acquireWaitPending = false
        }
        if (signal != VK_NULL_HANDLE) info.pSignalSemaphores(s.longs(signal))
        core.checked(vkQueueSubmit(core.queue, info, fence), "vkQueueSubmit")
    }

    private fun createFence(): Long = stackPush().use { s ->
        val p = s.mallocLong(1)
        vk(vkCreateFence(core.device, VkFenceCreateInfo.calloc(s).`sType$Default`(), null, p), "vkCreateFence")
        p[0]
    }

    override fun close() {
        if (ring.isOpen) {
            vk(vkEndCommandBuffer(commandBuffer()), "vkEndCommandBuffer")
            if (acquireWaitPending && !core.deviceLost) {
                submit(commandBuffers[ring.slot], signal = VK_NULL_HANDLE, fence = VK_NULL_HANDLE)
            }
            core.submissions.submit()
        }
        core.waitIdle()
        swapchain?.close()
        commandBuffers.forEach { vkFreeCommandBuffers(core.device, core.commandPool, it) }
        fences.forEach { vkDestroyFence(core.device, it, null) }
    }
}
