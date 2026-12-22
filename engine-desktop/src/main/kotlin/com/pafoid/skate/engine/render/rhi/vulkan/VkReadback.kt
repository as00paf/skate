package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RhiReadback
import org.lwjgl.system.MemoryStack.stackPush
import org.lwjgl.system.MemoryUtil
import org.lwjgl.vulkan.VK10.VK_ACCESS_HOST_READ_BIT
import org.lwjgl.vulkan.VK10.VK_ACCESS_MEMORY_READ_BIT
import org.lwjgl.vulkan.VK10.VK_ACCESS_MEMORY_WRITE_BIT
import org.lwjgl.vulkan.VK10.VK_ACCESS_TRANSFER_WRITE_BIT
import org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT
import org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL
import org.lwjgl.vulkan.VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT
import org.lwjgl.vulkan.VK10.VK_PIPELINE_STAGE_HOST_BIT
import org.lwjgl.vulkan.VK10.VK_PIPELINE_STAGE_TRANSFER_BIT
import org.lwjgl.vulkan.VK10.VK_QUEUE_FAMILY_IGNORED
import org.lwjgl.vulkan.VK10.VK_WHOLE_SIZE
import org.lwjgl.vulkan.VK10.vkCmdCopyImageToBuffer
import org.lwjgl.vulkan.VK10.vkCmdPipelineBarrier
import org.lwjgl.vulkan.VkBufferImageCopy
import org.lwjgl.vulkan.VkBufferMemoryBarrier
import org.lwjgl.vulkan.VkCommandBuffer
import org.lwjgl.vulkan.VkImageMemoryBarrier
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val FLOAT_BYTES = 4
private const val HALF_BYTES = 2
private const val CHANNELS = 4

/** How copied texels are stored, and how many bytes of each the caller gets. */
internal class ReadLayout(
    val texelBytes: Int,
    val outBytes: Int,
    val topFirst: Boolean = false,
    private val swapRedBlue: Boolean = false,
    private val halves: Boolean = false,
) {
    init {
        require(halves || outBytes <= texelBytes) { "Cannot read $outBytes bytes from a $texelBytes-byte texel" }
    }

    /** Writes at [out]'s position without moving it, bottom row first; half floats become native-order floats. */
    fun unpack(raw: ByteBuffer, width: Int, height: Int, out: ByteBuffer) {
        val from = raw.duplicate().order(ByteOrder.nativeOrder())
        val to = out.duplicate().order(ByteOrder.nativeOrder())
        for (row in 0 until height) {
            val source = VkOrientation.readRow(row, height, topFirst) * width * texelBytes
            val target = out.position() + row * width * outBytes
            when {
                halves -> for (c in 0 until width * CHANNELS) {
                    to.putFloat(target + c * FLOAT_BYTES, halfToFloat(from.getShort(source + c * HALF_BYTES).toInt()))
                }
                swapRedBlue || texelBytes != outBytes -> unpackTexels(from, source, to, target, width)
                else -> to.put(target, from, source, width * texelBytes)
            }
        }
    }

    private fun unpackTexels(from: ByteBuffer, source: Int, to: ByteBuffer, target: Int, width: Int) {
        for (x in 0 until width) for (b in 0 until outBytes) {
            val channel = if (swapRedBlue && b < 3) 2 - b else b
            to.put(target + x * outBytes + b, from.get(source + x * texelBytes + channel))
        }
    }

    companion object {
        private const val SUBNORMAL_EXPONENT = -24
        private const val EXPONENT_REBIAS = 127 - 15
        private const val MANTISSA_SHIFT = 23 - 10

        fun halfToFloat(bits: Int): Float {
            val exponent = bits ushr 10 and 0x1F
            val mantissa = bits and 0x3FF
            val magnitude = when (exponent) {
                0 -> Math.scalb(mantissa.toFloat(), SUBNORMAL_EXPONENT)
                0x1F -> Float.fromBits(0x7F800000 or (mantissa shl MANTISSA_SHIFT))
                else -> Float.fromBits((exponent + EXPONENT_REBIAS shl 23) or (mantissa shl MANTISSA_SHIFT))
            }
            return if (bits and 0x8000 != 0) -magnitude else magnitude
        }
    }
}

/** A color image to copy pixels from, in [restLayout] before and after the copy. */
internal class ReadSource(
    private val image: Long,
    private val aspect: Int,
    private val width: Int,
    private val height: Int,
    private val restLayout: Int,
    val layout: ReadLayout,
) {
    fun requireContains(rect: IntRect) =
        require(rect.x >= 0 && rect.y >= 0 && rect.x + rect.width <= width && rect.y + rect.height <= height) {
            "Readback of $rect outside a $width x $height target"
        }

    fun bytes(rect: IntRect): Int = rect.width * rect.height * layout.texelBytes

    fun copy(cmd: VkCommandBuffer, rect: IntRect, to: VkAllocBuffer) = stackPush().use { s ->
        imageBarrier(cmd, restLayout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)
        val offset = VkOrientation.rectOffset(rect.x, rect.y, rect.height, height, layout.topFirst)
        val region = VkBufferImageCopy.calloc(1, s)
        region[0].imageSubresource { it.aspectMask(aspect).mipLevel(0).baseArrayLayer(0).layerCount(1) }
            .imageOffset { it.set(offset[0], offset[1], 0) }
            .imageExtent { it.set(rect.width, rect.height, 1) }
        vkCmdCopyImageToBuffer(cmd, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, to.buffer, region)
        imageBarrier(cmd, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, restLayout)
        val visible = VkBufferMemoryBarrier.calloc(1, s)
        visible[0].`sType$Default`().srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(VK_ACCESS_HOST_READ_BIT)
            .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
            .buffer(to.buffer).offset(0).size(VK_WHOLE_SIZE)
        vkCmdPipelineBarrier(
            cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT, 0, null, visible, null,
        )
    }

    /** [staging] holds a finished [copy] of [rect]. */
    fun unpack(staging: VkAllocBuffer, rect: IntRect, out: ByteBuffer) {
        staging.invalidate()
        layout.unpack(MemoryUtil.memByteBuffer(staging.address, bytes(rect)), rect.width, rect.height, out)
    }

    private fun imageBarrier(cmd: VkCommandBuffer, from: Int, to: Int) = stackPush().use { s ->
        val barrier = VkImageMemoryBarrier.calloc(1, s)
        barrier[0].`sType$Default`().oldLayout(from).newLayout(to)
            .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).image(image)
            .subresourceRange {
                it.aspectMask(aspect).baseMipLevel(0).levelCount(1).baseArrayLayer(0).layerCount(1)
            }
            .srcAccessMask(VK_ACCESS_MEMORY_WRITE_BIT)
            .dstAccessMask(VK_ACCESS_MEMORY_READ_BIT or VK_ACCESS_MEMORY_WRITE_BIT)
        val stage = VK_PIPELINE_STAGE_ALL_COMMANDS_BIT
        vkCmdPipelineBarrier(cmd, stage, stage, 0, null, null, barrier)
    }
}

/**
 * Asynchronous readbacks: each is a copy recorded into the open frame, done when that frame's fence signals. A closed
 * readback returns its staging buffer once the GPU no longer writes it. [requireNoPass] throws inside a pass, where the
 * open frame cannot be submitted.
 */
internal class VkReadbackPool(
    private val core: VkCore,
    private val allocator: VkAllocator,
    private val frames: VkFrameLoop,
    private val requireNoPass: () -> Unit,
) : AutoCloseable {
    private val free = ArrayList<VkAllocBuffer>()
    private val live = LinkedHashSet<Readback>()

    val freeBuffers: Int get() = free.size

    fun start(source: ReadSource, rect: IntRect): RhiReadback {
        source.requireContains(rect)
        val cmd = frames.commandBuffer()
        val buffer = take(source.bytes(rect).toLong())
        source.copy(cmd, rect, buffer)
        return Readback(source, rect, buffer, core.submissions.submitted + 1).also { live += it }
    }

    private fun take(bytes: Long): VkAllocBuffer {
        val index = free.indexOfFirst { it.requested == bytes }
        if (index >= 0) return free.removeAt(index)
        free.forEach { it.close() }
        free.clear()
        return allocator.buffer(bytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT, MemoryKind.READBACK)
    }

    /** Only once the GPU is idle. */
    override fun close() {
        live.toList().forEach { it.close() }
        free.forEach { it.close() }
        free.clear()
    }

    private inner class Readback(
        private val source: ReadSource,
        private val rect: IntRect,
        private val buffer: VkAllocBuffer,
        private val serial: Long,
    ) : RhiReadback {
        private var closed = false

        override val size: Int = rect.width * rect.height * source.layout.outBytes

        override val isReady: Boolean get() = closed || frames.ring.isDone(serial) || core.deviceLost

        override fun read(out: ByteBuffer) {
            check(!closed) { "The readback is closed" }
            check(!core.deviceLost) { "The Vulkan device was lost before the readback was read" }
            require(out.remaining() >= size) {
                "Readback of $size bytes overflows the buffer (${out.remaining()} left)"
            }
            if (serial > core.submissions.submitted) {
                requireNoPass()
                frames.flushAndWait()
            }
            frames.ring.await(serial)
            source.unpack(buffer, rect, out)
        }

        override fun close() {
            if (closed) return
            closed = true
            live -= this
            if (frames.ring.isDone(serial)) free += buffer else core.destroyLater { free += buffer }
        }
    }
}
