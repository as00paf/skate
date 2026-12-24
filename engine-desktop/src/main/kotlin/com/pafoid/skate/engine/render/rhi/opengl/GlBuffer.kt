package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.glcommon.GlEnums
import java.lang.ref.Reference
import java.nio.ByteBuffer
import java.nio.FloatBuffer

/**
 * Index buffers upload through `GL_COPY_WRITE_BUFFER`: binding `GL_ELEMENT_ARRAY_BUFFER` would rebind the index buffer
 * of whatever VAO is bound.
 */
internal class GlBuffer private constructor(
    device: OpenGlDevice,
    override val usage: BufferUsage,
    override val update: BufferUpdate,
    size: Long,
) : RhiBuffer {
    private val api = device.api
    val id: Int = api.genBuffer()
    private val target = GlEnums.uploadTarget(usage)
    private val glUsage = GlEnums.usage(update)

    override var size: Long = size
        private set

    private var closed = false

    private fun bind() = api.bindBuffer(target, id)

    override fun update(offset: Long, data: FloatArray) {
        bind(); api.bufferSubData(target, offset, data)
    }

    /** The native call gets only the address; keep the buffer reachable until GL has copied it. */
    override fun update(offset: Long, data: FloatBuffer) {
        bind(); api.bufferSubData(target, offset, data)
        Reference.reachabilityFence(data)
    }

    override fun update(offset: Long, data: ByteBuffer) {
        bind(); api.bufferSubData(target, offset, data)
        Reference.reachabilityFence(data)
    }

    override fun resize(size: Long) {
        bind(); api.bufferData(target, size, glUsage)
        this.size = size
    }

    override fun replace(data: FloatArray) {
        bind(); api.bufferData(target, data, glUsage)
        size = data.size.toLong() * Float.SIZE_BYTES
    }

    override fun replace(data: IntArray) {
        bind(); api.bufferData(target, data, glUsage)
        size = data.size.toLong() * Int.SIZE_BYTES
    }

    override fun close() {
        if (closed) return
        closed = true
        api.deleteBuffer(id)
    }

    companion object {
        fun create(device: OpenGlDevice, usage: BufferUsage, update: BufferUpdate, size: Long) =
            GlBuffer(device, usage, update, size).also { it.resize(size) }

        fun create(device: OpenGlDevice, usage: BufferUsage, update: BufferUpdate, data: FloatArray) =
            GlBuffer(device, usage, update, 0).also { it.replace(data) }

        fun create(device: OpenGlDevice, usage: BufferUsage, update: BufferUpdate, data: IntArray) =
            GlBuffer(device, usage, update, 0).also { it.replace(data) }
    }
}
