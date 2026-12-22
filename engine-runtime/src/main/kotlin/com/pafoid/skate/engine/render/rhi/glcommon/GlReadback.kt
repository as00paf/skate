package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiReadback
import java.nio.ByteBuffer

/** Bytes per pixel of a color readback: GL takes half-float texels as halves but reads them as 32-bit floats. */
val PixelFormat.readbackBytes: Int get() = if (this == PixelFormat.RGBA16F) 16 else bytesPerPixel

/** Converts pixels as the driver read them to the layout the caller asked for, at `out`'s position. */
fun interface GlPixelPacker {
    fun pack(raw: ByteBuffer, pixels: Int, out: ByteBuffer)
}

/** How a readback asks the driver for pixels: a null [pack] copies them as they are. */
class GlPixelRead(
    val format: Int,
    val type: Int,
    val rawBytesPerPixel: Int,
    val bytesPerPixel: Int,
    val pack: GlPixelPacker? = null,
)

/**
 * Asynchronous readbacks of one GL context: each copies into a pixel-pack buffer followed by a fence. Closed readbacks
 * return their buffer, so a capture loop that keeps three in flight allocates three.
 */
class GlReadbackPool(private val api: GlApi) : AutoCloseable {
    private class PackBuffer(val id: Int, val bytes: Int)

    private val free = ArrayList<PackBuffer>()
    private val live = LinkedHashSet<Readback>()

    /** [read] is asked with the attachment bound for reading. */
    fun start(framebuffer: Int, attachment: Int, rect: IntRect, read: () -> GlPixelRead): RhiReadback {
        api.bindFramebuffer(Gl.READ_FRAMEBUFFER, framebuffer)
        if (framebuffer != 0) api.readBuffer(Gl.COLOR_ATTACHMENT0 + attachment)
        api.pixelStorei(Gl.PACK_ALIGNMENT, 1)
        val how = read()
        val pixels = rect.width * rect.height
        val buffer = take(pixels * how.rawBytesPerPixel)
        api.readPixels(rect.x, rect.y, rect.width, rect.height, how.format, how.type, 0L)
        api.bindBuffer(Gl.PIXEL_PACK_BUFFER, 0)
        api.bindFramebuffer(Gl.READ_FRAMEBUFFER, 0)
        return Readback(buffer, how, pixels, api.fenceSync()).also { live += it }
    }

    /** Leaves the buffer bound. */
    private fun take(bytes: Int): PackBuffer {
        val index = free.indexOfFirst { it.bytes == bytes }
        if (index >= 0) return free.removeAt(index).also { api.bindBuffer(Gl.PIXEL_PACK_BUFFER, it.id) }
        free.forEach { api.deleteBuffer(it.id) }
        free.clear()
        val buffer = PackBuffer(api.genBuffer(), bytes)
        api.bindBuffer(Gl.PIXEL_PACK_BUFFER, buffer.id)
        api.bufferData(Gl.PIXEL_PACK_BUFFER, bytes.toLong(), Gl.STREAM_READ)
        return buffer
    }

    /** The context is gone, its names with it: nothing is deleted, and readbacks in flight can no longer be read. */
    fun lose() {
        live.forEach { it.lost = true }
        live.clear()
        free.clear()
    }

    override fun close() {
        live.toList().forEach { it.close() }
        free.forEach { api.deleteBuffer(it.id) }
        free.clear()
    }

    private inner class Readback(
        private val buffer: PackBuffer,
        private val how: GlPixelRead,
        private val pixels: Int,
        private var fence: Long,
    ) : RhiReadback {
        var lost = false
        private var closed = false

        override val size: Int get() = pixels * how.bytesPerPixel

        override val isReady: Boolean get() = closed || lost || signaled(0L)

        private fun signaled(timeoutNanos: Long): Boolean {
            if (fence == 0L) return true
            val state = api.clientWaitSync(fence, Gl.SYNC_FLUSH_COMMANDS_BIT, timeoutNanos)
            check(state != Gl.WAIT_FAILED) { "Waiting for a readback failed: GL error ${api.getError()}" }
            if (state != Gl.TIMEOUT_EXPIRED) deleteFence()
            return fence == 0L
        }

        override fun read(out: ByteBuffer) {
            check(!closed) { "The readback is closed" }
            check(!lost) { "The graphics context was lost before the readback was read" }
            require(out.remaining() >= size) {
                "Readback of $size bytes overflows the buffer (${out.remaining()} left)"
            }
            while (!signaled(WAIT_NANOS)) Unit
            api.bindBuffer(Gl.PIXEL_PACK_BUFFER, buffer.id)
            try {
                val raw = checkNotNull(api.mapBufferRead(Gl.PIXEL_PACK_BUFFER, 0L, buffer.bytes.toLong())) {
                    "Mapping a readback failed: GL error ${api.getError()}"
                }
                val pack = how.pack
                if (pack != null) pack.pack(raw, pixels, out) else out.duplicate().put(raw)
                check(api.unmapBuffer(Gl.PIXEL_PACK_BUFFER)) { "The readback's memory was lost while it was read" }
            } finally {
                api.bindBuffer(Gl.PIXEL_PACK_BUFFER, 0)
            }
        }

        private fun deleteFence() {
            if (fence != 0L) api.deleteSync(fence)
            fence = 0L
        }

        override fun close() {
            if (closed) return
            closed = true
            if (lost) return
            live -= this
            deleteFence()
            free += buffer
        }
    }

    private companion object {
        const val WAIT_NANOS = 100_000_000L
    }
}
