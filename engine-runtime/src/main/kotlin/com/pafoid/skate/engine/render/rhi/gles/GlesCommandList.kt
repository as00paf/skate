package com.pafoid.skate.engine.render.rhi.gles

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
import com.pafoid.skate.engine.render.rhi.glcommon.GlUniformWriter

/**
 * [GlPassOps] plus the GL ES context-loss hooks: a target read before anything rendered into it since a restore is
 * reported ([GlesDevice.reportLostContents]), and rendering into one clears its flag.
 */
internal class GlesCommandList(private val device: GlesDevice) : RhiCommandList {
    private val pass = GlPassOps(device.api, device.state)

    /** After a context loss: the new context has GL's default clear depth. */
    fun reset() = pass.reset()

    override fun setPipeline(pipeline: RhiPipeline) {
        val p = pipeline as GlesPipeline
        val shader = p.shader
        device.programs.use(shader.program)
        if (shader.clampsInShader) {
            val offset = p.desc.state.polygonOffset
            shader.params.set(GlslToGles.DEPTH_CLAMP_UNIFORM, if (p.desc.state.depth.clamp) 1 else 0)
            shader.params.set(GlslToGles.DEPTH_OFFSET_UNIFORM, offset?.factor ?: 0f, offset?.units ?: 0f)
        }
        device.state.apply(p.desc.state)
        pass.mode = p.mode
    }

    override fun setVertexInput(input: RhiVertexInput) {
        device.bindings.bindVao((input as GlesVertexInput).vao)
    }

    override fun setTexture(slot: Int, texture: RhiTexture?) {
        if (texture == null) {
            device.bindings.bindTexture(slot, 0, GlPassOps.KIND_2D)
            return
        }
        val gles = texture as GlesTexture
        gles.owner?.let { if (it.contentsLost) device.reportLostContents(it) }
        device.bindings.bindTexture(slot, gles.id, GlPassOps.textureKind(texture.desc.type))
    }

    override fun setScissor(rect: IntRect?) {
        if (rect == null) {
            device.state.disableScissor()
        } else {
            device.state.setScissor(rect.x, rect.y, rect.width, rect.height)
        }
    }

    override fun draw(vertexCount: Int, firstVertex: Int, instances: Int) =
        pass.draw(vertexCount, firstVertex, instances)

    override fun drawIndexed(indexCount: Int, firstIndex: Int, instances: Int) =
        pass.drawIndexed(indexCount, firstIndex, instances)

    override fun setUniformBuffer(binding: Int, buffer: RhiBuffer, offset: Long, size: Long) =
        pass.setUniformBuffer(binding, (buffer as GlesBuffer).id, buffer.size, offset, size)

    override fun setParams(params: ShaderParams) = (params as GlUniformWriter).use()

    override fun beginTimer(timer: RhiTimer) {
        (timer as? GlesTimer)?.begin()
    }

    override fun endTimer(timer: RhiTimer) {
        (timer as? GlesTimer)?.end()
    }

    override fun beginPass(target: RhiRenderTarget?, layer: Int, clear: ClearValues?, viewport: IntRect?) {
        val t = target as GlesRenderTarget?
        pass.beginPass(t, layer, clear, viewport)
        t?.contentsLost = false
    }

    override fun endPass() = pass.endPass()

    override fun blit(
        src: RhiRenderTarget,
        dst: RhiRenderTarget?,
        srcRect: IntRect?,
        dstRect: IntRect?,
        filter: Filter,
        mask: BlitMask,
    ) {
        val from = src as GlesRenderTarget
        val to = dst as GlesRenderTarget?
        if (from.contentsLost) device.reportLostContents(from)
        to?.contentsLost = false
        pass.blit(from, to, srcRect, dstRect, filter, mask)
    }
}
