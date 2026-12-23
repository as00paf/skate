package com.pafoid.skate.engine.render.ui

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.render.ui.QuadStream.Companion.INDICES_PER_QUAD
import com.pafoid.skate.engine.utils.RenderConsts2D.VERTEX_SIZE
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Matrix4f

/** Top-left-origin pixel ortho projection. */
class UiBatchRenderer {
    private val quads = QuadStream(VertexLayouts.BATCH_2D, 4 * VERTEX_SIZE)
    private val projection = Matrix4f()
    private val view = Matrix4f()

    fun render(list: UiDrawList, shader: Shader, screenWidth: Int, screenHeight: Int) {
        if (list.quadCount == 0) return

        projection.identity().ortho(0f, screenWidth.toFloat(), screenHeight.toFloat(), 0f, -1f, 1f)
        shader.start()
        shader.uploadMat4f(Uniforms.PROJECTION, projection)
        shader.uploadMat4f(Uniforms.VIEW, view.identity())
        shader.uploadIntArray(Uniforms.TEXTURES, SAMPLERS)

        val vertexInput = quads.upload(list.vertexData, list.quadCount)

        val cmd = RhiContext.require().commandList()
        val pipeline = pipelines.get(shader, vertexInput.layout) ?: return
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(vertexInput)
        for (batch in list.batches) {
            batch.texture?.let { cmd.setTexture(0, it.rhi) }
            val s = batch.scissor
            cmd.setScissor(if (s == null) null else scissorRect(s.x, screenHeight - (s.y + s.h), s.w, s.h))
            cmd.drawIndexed(batch.quadCount * INDICES_PER_QUAD, batch.firstQuad * INDICES_PER_QUAD)
        }
        cmd.setScissor(null)
    }

    private val pipelines = PipelineCache(PipelineStates.UI)

    private var lastScissor: IntRect? = null

    private fun scissorRect(x: Int, y: Int, w: Int, h: Int): IntRect {
        val last = lastScissor
        if (last != null && last.x == x && last.y == y && last.width == w && last.height == h) return last
        return IntRect(x, y, w, h).also { lastScissor = it }
    }

    fun destroy() {
        quads.destroy()
        pipelines.close()
    }

    private companion object {
        val SAMPLERS = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7)
    }
}
