package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.BlitMask
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiTimer
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.ShaderParams
import com.pafoid.skate.engine.render.rhi.glcommon.GlPassOps
import com.pafoid.skate.engine.render.rhi.glcommon.GlTimer
import com.pafoid.skate.engine.render.rhi.glcommon.GlUniformWriter

/** One per [OpenGlDevice]. */
internal class GlCommandList(device: OpenGlDevice) : RhiCommandList {
    private val state = device.state
    private val bindings = device.bindings
    private val programs = device.programs
    private val pass = GlPassOps(device.api, state)

    override fun setPipeline(pipeline: RhiPipeline) {
        val p = pipeline as GlPipeline
        programs.use(p.program)
        state.apply(p.desc.state)
        pass.mode = p.mode
    }

    override fun setVertexInput(input: RhiVertexInput) {
        bindings.bindVao((input as GlVertexInput).vao)
    }

    override fun setTexture(slot: Int, texture: RhiTexture?) {
        if (texture == null) {
            bindings.bindTexture(slot, 0, GlPassOps.KIND_2D)
        } else {
            bindings.bindTexture(slot, (texture as GlTexture).id, GlPassOps.textureKind(texture.desc.type))
        }
    }

    override fun setScissor(rect: IntRect?) {
        if (rect == null) {
            state.disableScissor()
        } else {
            state.setScissor(rect.x, rect.y, rect.width, rect.height)
        }
    }

    override fun draw(vertexCount: Int, firstVertex: Int, instances: Int) =
        pass.draw(vertexCount, firstVertex, instances)

    override fun drawIndexed(indexCount: Int, firstIndex: Int, instances: Int) =
        pass.drawIndexed(indexCount, firstIndex, instances)

    override fun setUniformBuffer(binding: Int, buffer: RhiBuffer, offset: Long, size: Long) =
        pass.setUniformBuffer(binding, (buffer as GlBuffer).id, buffer.size, offset, size)

    override fun setParams(params: ShaderParams) = (params as GlUniformWriter).use()

    override fun beginTimer(timer: RhiTimer) {
        (timer as? GlTimer)?.begin()
    }

    override fun endTimer(timer: RhiTimer) {
        (timer as? GlTimer)?.end()
    }

    override fun beginPass(target: RhiRenderTarget?, layer: Int, clear: ClearValues?, viewport: IntRect?) =
        pass.beginPass(target as GlRenderTarget?, layer, clear, viewport)

    override fun endPass() = pass.endPass()

    override fun blit(
        src: RhiRenderTarget,
        dst: RhiRenderTarget?,
        srcRect: IntRect?,
        dstRect: IntRect?,
        filter: Filter,
        mask: BlitMask,
    ) =
        pass.blit(src as GlRenderTarget, dst as GlRenderTarget?, srcRect, dstRect, filter, mask)
}
