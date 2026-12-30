package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.IntRect
import org.lwjgl.system.MemoryStack.stackPush
import org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL
import org.lwjgl.vulkan.VK10.vkCmdCopyBufferToImage
import org.lwjgl.vulkan.VkBufferImageCopy
import org.lwjgl.vulkan.VkCommandBuffer
import java.nio.ByteBuffer

/**
 * Records region uploads into the open frame, so they neither submit nor wait. Regions of one texture that follow each
 * other form a group with one layout transition before and one after; any other command closes the group first.
 */
internal class VkRegionUploads(private val core: VkCore, private val frames: VkFrameResources) {
    private lateinit var loop: VkFrameLoop
    private lateinit var commands: VkCommandList
    private var group: VkRhiTexture? = null
    private val written = UploadRects()

    fun attach(loop: VkFrameLoop, commands: VkCommandList) {
        this.loop = loop
        this.commands = commands
    }

    /** False when nothing was recorded: no frame is open, or a pass is, and a pass cannot hold copies. */
    fun record(texture: VkRhiTexture, rect: IntRect, bytes: ByteBuffer, size: Int): Boolean {
        if (!::loop.isInitialized || !loop.isOpen || commands.inPass) return false
        val cmd = loop.recordingBuffer
        if (group !== texture) {
            finish(cmd)
            texture.transition(cmd, texture.sampledLayout, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
            group = texture
        }
        if (written.add(rect.x, rect.y, rect.width, rect.height)) {
            texture.transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
        }
        val offset = frames.pushUpload(bytes, size.toLong())
        stackPush().use { s ->
            val region = VkBufferImageCopy.calloc(1, s)
            region[0].bufferOffset(offset)
                .imageSubresource { it.aspectMask(texture.aspect).mipLevel(0).baseArrayLayer(0).layerCount(1) }
                .imageOffset { it.set(rect.x, rect.y, 0) }
                .imageExtent { it.set(rect.width, rect.height, 1) }
            vkCmdCopyBufferToImage(
                cmd, frames.lastUploadBuffer, texture.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region,
            )
        }
        texture.recordedIn = core.submissions.submitted + 1
        return true
    }

    fun finish(cmd: VkCommandBuffer) {
        val texture = group ?: return
        group = null
        written.clear()
        texture.transition(cmd, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, texture.sampledLayout)
    }

    /**
     * Before a one-shot on [texture]: it would run ahead of the regions the open frame still holds. Submits what the
     * frame has so far, an open pass included, and waits.
     */
    fun settle(texture: VkRhiTexture) {
        if (texture.recordedIn <= core.submissions.submitted) return
        commands.interruptPass(loop::flushAndWait)
    }
}

/** The regions written since the last barrier. */
internal class UploadRects {
    private var sides = IntArray(INITIAL * SIDES)
    private var used = 0

    /** True when the region overlaps one added before: the copy needs a barrier, and only this region is kept. */
    fun add(x: Int, y: Int, width: Int, height: Int): Boolean {
        val overlaps = overlaps(x, y, x + width, y + height)
        if (overlaps) used = 0
        if (used + SIDES > sides.size) sides = sides.copyOf(sides.size * 2)
        sides[used++] = x
        sides[used++] = y
        sides[used++] = x + width
        sides[used++] = y + height
        return overlaps
    }

    private fun overlaps(minX: Int, minY: Int, maxX: Int, maxY: Int): Boolean {
        for (i in 0 until used step SIDES) {
            val columns = minX < sides[i + 2] && maxX > sides[i]
            val rows = minY < sides[i + 3] && maxY > sides[i + 1]
            if (columns && rows) return true
        }
        return false
    }

    fun clear() {
        used = 0
    }

    private companion object {
        const val SIDES = 4
        const val INITIAL = 16
    }
}
