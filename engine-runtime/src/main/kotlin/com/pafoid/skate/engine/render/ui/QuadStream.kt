package com.pafoid.skate.engine.render.ui

import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import java.nio.FloatBuffer

/**
 * Quads rewritten whole every frame, four vertices each, drawn as six indices. The buffers only grow, so [upload]
 * allocates nothing once they are big enough.
 */
class QuadStream(
    private val desc: VertexLayoutDesc,
    private val floatsPerQuad: Int,
    private val device: () -> RhiDevice = RhiContext::require,
) {
    private class Buffers(
        val layout: RhiVertexLayout, val vertices: RhiBuffer, val indices: RhiBuffer, val input: RhiVertexInput,
    )

    private var buffers: Buffers? = null
    private var staging: FloatBuffer? = null
    private var indexedQuads = 0
    private var vertexBytes = 0L

    /** The first [quads] of [data], ready to draw. */
    fun upload(data: FloatArray, quads: Int): RhiVertexInput {
        val target = buffersFor(quads)
        val floats = quads * floatsPerQuad
        val source = stagingFor(floats)
        if (floats.toLong() * Float.SIZE_BYTES > vertexBytes) {
            vertexBytes = source.capacity().toLong() * Float.SIZE_BYTES
            target.vertices.resize(vertexBytes)
        }
        source.clear()
        source.put(data, 0, floats).flip()
        target.vertices.update(0, source)
        return target.input
    }

    private fun stagingFor(floats: Int): FloatBuffer {
        val current = staging
        if (current != null && current.capacity() >= floats) return current
        val capacity = maxOf(floats, (current?.capacity() ?: 0) * 2)
        current?.let { NativeMemory.free(it) }
        return NativeMemory.allocFloats(capacity).also { staging = it }
    }

    private fun buffersFor(quads: Int): Buffers {
        val current = buffers ?: return create(maxOf(quads, MIN_QUADS)).also { buffers = it }
        if (quads > indexedQuads) {
            indexedQuads = maxOf(quads, indexedQuads * 2)
            current.indices.replace(quadIndices(indexedQuads))
        }
        return current
    }

    private fun create(quads: Int): Buffers {
        indexedQuads = quads
        val rhi = device()
        val vertices = rhi.createBuffer(BufferUsage.VERTEX, BufferUpdate.DYNAMIC, FloatArray(0))
        val indices = rhi.createBuffer(BufferUsage.INDEX, BufferUpdate.DYNAMIC, quadIndices(quads))
        val layout = rhi.createVertexLayout(desc)
        return Buffers(layout, vertices, indices, rhi.createVertexInput(layout, listOf(vertices), indices))
    }

    fun destroy() {
        buffers?.apply {
            input.close()
            vertices.close()
            indices.close()
            layout.close()
        }
        buffers = null
        staging?.let { NativeMemory.free(it) }
        staging = null
        indexedQuads = 0
        vertexBytes = 0L
    }

    companion object {
        const val INDICES_PER_QUAD = 6
        private const val MIN_QUADS = 256

        /** 3,2,0 / 0,2,1 per quad, as RenderBatch2D. */
        fun quadIndices(quads: Int): IntArray {
            val idx = IntArray(quads * INDICES_PER_QUAD)
            for (q in 0 until quads) {
                val o = q * 4
                val i = q * INDICES_PER_QUAD
                idx[i] = o + 3; idx[i + 1] = o + 2; idx[i + 2] = o
                idx[i + 3] = o; idx[i + 4] = o + 2; idx[i + 5] = o + 1
            }
            return idx
        }
    }
}
