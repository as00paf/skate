package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer

/**
 * A GL ES buffer object with a CPU copy of its contents ([shadow], direct): every write goes to the copy, then to
 * GL from it, so the copy doubles as the upload staging area and lets [restore] refill the buffer after a context loss.
 * Index buffers upload through `GL_COPY_WRITE_BUFFER`, never the bound VAO's `GL_ELEMENT_ARRAY_BUFFER`.
 */
internal class GlesBuffer(
    private val device: GlesDevice,
    override val usage: BufferUsage,
    override val update: BufferUpdate,
) : RhiBuffer, GlesObject {
    private val api get() = device.api
    var id: Int = api.genBuffer()
        private set
    private val target = GlesFormats.uploadTarget(usage)
    private val glUsage = GlesFormats.usage(update)

    override var size: Long = 0
        private set

    private var shadow: ByteBuffer = EMPTY
    private var floats: FloatBuffer = shadow.asFloatBuffer()
    private var ints: IntBuffer = shadow.asIntBuffer()
    private var closed = false

    override fun update(offset: Long, data: FloatArray) {
        val bytes = data.size * Float.SIZE_BYTES
        checkFits(offset, bytes)
        if (offset % Float.SIZE_BYTES == 0L) {
            floats.position((offset / Float.SIZE_BYTES).toInt())
            floats.put(data)
        } else {
            for (i in data.indices) shadow.putFloat(offset.toInt() + i * Float.SIZE_BYTES, data[i])
        }
        upload(offset, bytes)
    }

    override fun update(offset: Long, data: FloatBuffer) {
        val bytes = data.remaining() * Float.SIZE_BYTES
        checkFits(offset, bytes)
        val start = data.position()
        if (offset % Float.SIZE_BYTES == 0L) {
            floats.position((offset / Float.SIZE_BYTES).toInt())
            floats.put(data)
        } else {
            for (i in 0 until data.remaining()) shadow.putFloat(offset.toInt() + i * Float.SIZE_BYTES, data.get(start + i))
        }
        data.position(start)
        upload(offset, bytes)
    }

    override fun update(offset: Long, data: ByteBuffer) {
        val bytes = data.remaining()
        checkFits(offset, bytes)
        val start = data.position()
        shadow.position(offset.toInt())
        shadow.put(data)
        data.position(start)
        shadow.clear()
        upload(offset, bytes)
    }

    override fun resize(size: Long) {
        ensureCapacity(size)
        this.size = size
        bind()
        api.bufferData(target, size, glUsage)
    }

    override fun replace(data: FloatArray) {
        ensureCapacity(data.size.toLong() * Float.SIZE_BYTES)
        floats.clear()
        floats.put(data)
        size = data.size.toLong() * Float.SIZE_BYTES
        uploadAll()
    }

    override fun replace(data: IntArray) {
        ensureCapacity(data.size.toLong() * Int.SIZE_BYTES)
        ints.clear()
        ints.put(data)
        size = data.size.toLong() * Int.SIZE_BYTES
        uploadAll()
    }

    override fun lose() {
        id = 0
    }

    override fun restore() {
        id = api.genBuffer()
        if (size > 0) uploadAll() else {
            bind()
            api.bufferData(target, 0, glUsage)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        device.unregister(this)
        if (!device.isContextLost) api.deleteBuffer(id)
        shadow = EMPTY
    }

    private fun bind() = api.bindBuffer(target, id)

    private fun checkFits(offset: Long, bytes: Int) =
        require(offset >= 0 && offset + bytes <= size) { "Write of $bytes bytes at $offset outside the $size-byte buffer" }

    private fun upload(offset: Long, bytes: Int) {
        if (bytes == 0) return
        shadow.limit((offset + bytes).toInt()).position(offset.toInt())
        bind()
        api.bufferSubData(target, offset, shadow)
        shadow.clear()
    }

    private fun uploadAll() {
        shadow.limit(size.toInt()).position(0)
        bind()
        api.bufferData(target, shadow, glUsage)
        shadow.clear()
    }

    private fun ensureCapacity(bytes: Long) {
        require(bytes <= Int.MAX_VALUE) { "Buffer of $bytes bytes is too large" }
        if (shadow.capacity() >= bytes) return
        shadow = ByteBuffer.allocateDirect(bytes.toInt()).order(ByteOrder.nativeOrder())
        floats = shadow.asFloatBuffer()
        ints = shadow.asIntBuffer()
    }

    private companion object {
        val EMPTY: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }
}
