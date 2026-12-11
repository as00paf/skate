package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.EngineStats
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
import com.pafoid.skate.engine.render.rhi.TextureType

/** Immediate command list of a [GlesDevice], the GL 3.3 one's twin. */
internal class GlesCommandList(private val device: GlesDevice) : RhiCommandList {
    private val api get() = device.api

    /** Last `glClearDepthf` value (GL's default is 1). */
    private var clearDepth = 1f

    /** Primitive mode of the bound pipeline. */
    private var mode = Gles.TRIANGLES

    /** After a context loss: the new context has GL's default clear depth. */
    fun reset() {
        clearDepth = 1f
    }

    override fun setPipeline(pipeline: RhiPipeline) {
        val p = pipeline as GlesPipeline
        val shader = p.shader
        device.programs.use(shader.program)
        if (shader.clampsInShader) shader.glesParams.set(GlslToGles.DEPTH_CLAMP_UNIFORM, if (p.desc.state.depth.clamp) 1 else 0)
        device.state.apply(p.desc.state)
        mode = p.mode
    }

    override fun setVertexInput(input: RhiVertexInput) {
        device.bindings.bindVao((input as GlesVertexInput).vao)
    }

    override fun setTexture(slot: Int, texture: RhiTexture?) {
        if (texture == null) {
            device.bindings.bindTexture(slot, 0, GlesDevice.KIND_2D)
            return
        }
        val kind = when (texture.desc.type) {
            TextureType.TEXTURE_2D -> GlesDevice.KIND_2D
            TextureType.TEXTURE_2D_ARRAY -> GlesDevice.KIND_2D_ARRAY
            TextureType.CUBE -> GlesDevice.KIND_CUBE
        }
        val gles = texture as GlesTexture
        gles.owner?.let { if (it.contentsLost) device.reportLostContents(it) }
        device.bindings.bindTexture(slot, gles.id, kind)
    }

    override fun setScissor(rect: IntRect?) {
        if (rect == null) device.state.disableScissor()
        else device.state.setScissor(rect.x, rect.y, rect.width, rect.height)
    }

    override fun draw(vertexCount: Int, firstVertex: Int, instances: Int) {
        if (instances == 1) api.drawArrays(mode, firstVertex, vertexCount)
        else api.drawArraysInstanced(mode, firstVertex, vertexCount, instances)
        EngineStats.drawCalls.incrementAndGet()
    }

    override fun drawIndexed(indexCount: Int, firstIndex: Int, instances: Int) {
        val offset = firstIndex.toLong() * Int.SIZE_BYTES
        if (instances == 1) api.drawElements(mode, indexCount, Gles.UNSIGNED_INT, offset)
        else api.drawElementsInstanced(mode, indexCount, Gles.UNSIGNED_INT, offset, instances)
        EngineStats.drawCalls.incrementAndGet()
    }

    override fun setUniformBuffer(binding: Int, buffer: RhiBuffer, offset: Long, size: Long) {
        val id = (buffer as GlesBuffer).id
        if (offset == 0L && size < 0) api.bindBufferBase(Gles.UNIFORM_BUFFER, binding, id)
        else api.bindBufferRange(Gles.UNIFORM_BUFFER, binding, id, offset, if (size < 0) buffer.size - offset else size)
    }

    override fun setParams(params: ShaderParams) = (params as GlesShaderParams).use()

    override fun beginTimer(timer: RhiTimer) {
        (timer as? GlesTimer)?.begin()
    }

    override fun endTimer(timer: RhiTimer) {
        (timer as? GlesTimer)?.end()
    }

    override fun beginPass(target: RhiRenderTarget?, layer: Int, clear: ClearValues?, viewport: IntRect?) {
        val t = target as GlesRenderTarget?
        api.bindFramebuffer(Gles.FRAMEBUFFER, t?.fbo ?: 0)
        t?.attachLayer(layer)
        t?.contentsLost = false
        when {
            viewport != null -> api.viewport(viewport.x, viewport.y, viewport.width, viewport.height)
            t != null -> api.viewport(0, 0, t.width, t.height)
            else -> throw IllegalArgumentException("A back buffer pass needs a viewport")
        }
        if (clear != null) clear(clear)
    }

    /** Clears like a Vulkan load op: whole attachment, whatever the scissor and depth-write state. */
    private fun clear(clear: ClearValues) {
        val color = clear.color
        val depth = clear.depth
        var mask = 0
        if (color != null) {
            api.clearColor(color[0], color[1], color[2], color[3])
            mask = mask or Gles.COLOR_BUFFER_BIT
        }
        if (depth != null) {
            if (depth != clearDepth) {
                api.clearDepthf(depth)
                clearDepth = depth
            }
            // Depth writes stay on afterwards: every draw sets its own with its pipeline
            device.state.setDepthWrite(true)
            mask = mask or Gles.DEPTH_BUFFER_BIT
        }
        if (mask == 0) return
        device.state.disableScissor()
        api.clear(mask)
    }

    override fun endPass() {
        api.bindFramebuffer(Gles.FRAMEBUFFER, 0)
    }

    override fun blit(src: RhiRenderTarget, dst: RhiRenderTarget?, srcRect: IntRect?, dstRect: IntRect?, filter: Filter, mask: BlitMask) {
        val from = src as GlesRenderTarget
        val to = dst as GlesRenderTarget?
        if (from.contentsLost) device.reportLostContents(from)
        to?.contentsLost = false
        require(dstRect != null || to != null) { "A blit to the back buffer needs a destination rect" }
        require(!mask.depth || (to != null && filter == Filter.NEAREST)) { "Depth blits go target to target with NEAREST" }
        val glFilter = when (filter) {
            Filter.NEAREST -> Gles.NEAREST
            Filter.LINEAR -> Gles.LINEAR
            else -> throw IllegalArgumentException("Blits filter with NEAREST or LINEAR, not $filter")
        }
        api.bindFramebuffer(Gles.READ_FRAMEBUFFER, from.fbo)
        api.bindFramebuffer(Gles.DRAW_FRAMEBUFFER, to?.fbo ?: 0)
        api.blitFramebuffer(
            srcRect?.x ?: 0, srcRect?.y ?: 0,
            srcRect?.let { it.x + it.width } ?: from.width, srcRect?.let { it.y + it.height } ?: from.height,
            dstRect?.x ?: 0, dstRect?.y ?: 0,
            dstRect?.let { it.x + it.width } ?: to!!.width, dstRect?.let { it.y + it.height } ?: to!!.height,
            (if (mask.color) Gles.COLOR_BUFFER_BIT else 0) or (if (mask.depth) Gles.DEPTH_BUFFER_BIT else 0), glFilter,
        )
        api.bindFramebuffer(Gles.FRAMEBUFFER, 0)
    }
}
