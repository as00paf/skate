package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiVertexInput

/** The full-screen quad a cloud pass draws, created on first use. */
internal class CloudQuad(private val device: () -> RhiDevice) {
    private var buffer: RhiBuffer? = null
    private var input: RhiVertexInput? = null

    fun get(): RhiVertexInput {
        input?.let { return it }
        val d = device()
        val vertices = d.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, QUAD)
        buffer = vertices
        val layout = d.createVertexLayout(VertexLayouts.FULLSCREEN_2D)
        return d.createVertexInput(layout, listOf(vertices)).also { input = it }
    }

    fun destroy() {
        input?.close()
        buffer?.close()
        input = null
        buffer = null
    }

    companion object {
        const val VERTICES = 6
        private val QUAD = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
    }
}
