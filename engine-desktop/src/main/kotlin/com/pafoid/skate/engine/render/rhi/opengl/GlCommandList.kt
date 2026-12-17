package com.pafoid.skate.engine.render.rhi.opengl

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
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.rhi.glcommon.GlTimer
/** One per [OpenGlDevice]: its caches and the current topology and clear depth. */
internal class GlCommandList(device: OpenGlDevice) : RhiCommandList {
    private val api = device.api
    private val state = device.state
    private val bindings = device.bindings
    private val programs = device.programs
    private var clearDepth = 1f

    private var mode = Gl.TRIANGLES

    override fun setPipeline(pipeline: RhiPipeline) {
        val p = pipeline as GlPipeline
        programs.use(p.program)
        state.apply(p.desc.state)
        mode = p.mode
    }

    override fun setVertexInput(input: RhiVertexInput) {
        bindings.bindVao((input as GlVertexInput).vao)
    }

    override fun setTexture(slot: Int, texture: RhiTexture?) {
        if (texture == null) {
            bindings.bindTexture(slot, 0, OpenGlDevice.KIND_2D)
            return
        }
        val kind = when (texture.desc.type) {
            TextureType.TEXTURE_2D -> OpenGlDevice.KIND_2D
            TextureType.TEXTURE_2D_ARRAY -> OpenGlDevice.KIND_2D_ARRAY
            TextureType.CUBE -> OpenGlDevice.KIND_CUBE
        }
        bindings.bindTexture(slot, (texture as GlTexture).id, kind)
    }

    override fun setScissor(rect: IntRect?) {
        if (rect == null) {
            state.disableScissor()
        } else {
            state.setScissor(rect.x, rect.y, rect.width, rect.height)
        }
    }

    override fun draw(vertexCount: Int, firstVertex: Int, instances: Int) {
        if (instances == 1) {
            api.drawArrays(mode, firstVertex, vertexCount)
        } else {
            api.drawArraysInstanced(mode, firstVertex, vertexCount, instances)
        }
        EngineStats.drawCalls.incrementAndGet()
    }

    override fun drawIndexed(indexCount: Int, firstIndex: Int, instances: Int) {
        val offset = firstIndex.toLong() * Int.SIZE_BYTES
        if (instances == 1) {
            api.drawElements(mode, indexCount, Gl.UNSIGNED_INT, offset)
        } else {
            api.drawElementsInstanced(mode, indexCount, Gl.UNSIGNED_INT, offset, instances)
        }
        EngineStats.drawCalls.incrementAndGet()
    }

    override fun setUniformBuffer(binding: Int, buffer: RhiBuffer, offset: Long, size: Long) {
        val id = (buffer as GlBuffer).id
        if (offset == 0L && size < 0) {
            api.bindBufferBase(Gl.UNIFORM_BUFFER, binding, id)
        } else {
            api.bindBufferRange(Gl.UNIFORM_BUFFER, binding, id, offset, if (size < 0) buffer.size - offset else size)
        }
    }

    override fun setParams(params: ShaderParams) = programs.use((params as GlShaderParams).program)

    override fun beginTimer(timer: RhiTimer) {
        (timer as? GlTimer)?.begin()
    }

    override fun endTimer(timer: RhiTimer) {
        (timer as? GlTimer)?.end()
    }

    override fun beginPass(target: RhiRenderTarget?, layer: Int, clear: ClearValues?, viewport: IntRect?) {
        val gl = target as GlRenderTarget?
        api.bindFramebuffer(Gl.FRAMEBUFFER, gl?.fbo ?: 0)
        gl?.attachLayer(layer)
        when {
            viewport != null -> api.viewport(viewport.x, viewport.y, viewport.width, viewport.height)
            gl != null -> api.viewport(0, 0, gl.width, gl.height)
            else -> throw IllegalArgumentException("A back buffer pass needs a viewport")
        }
        if (clear != null) clear(clear)
    }

    /** Like a Vulkan load op: whole attachment, whatever the scissor and depth-write state. */
    private fun clear(clear: ClearValues) {
        val color = clear.color
        val depth = clear.depth
        var mask = 0
        if (color != null) {
            api.clearColor(color[0], color[1], color[2], color[3])
            mask = mask or Gl.COLOR_BUFFER_BIT
        }
        if (depth != null) {
            if (depth != clearDepth) {
                api.clearDepthf(depth)
                clearDepth = depth
            }
            // Depth writes stay on afterwards: every draw sets its own with its pipeline
            state.setDepthWrite(true)
            mask = mask or Gl.DEPTH_BUFFER_BIT
        }
        if (mask == 0) return
        state.disableScissor()
        api.clear(mask)
    }

    override fun endPass() {
        api.bindFramebuffer(Gl.FRAMEBUFFER, 0)
    }

    override fun blit(src: RhiRenderTarget, dst: RhiRenderTarget?, srcRect: IntRect?, dstRect: IntRect?, filter: Filter, mask: BlitMask) {
        val from = src as GlRenderTarget
        val to = dst as GlRenderTarget?
        require(dstRect != null || to != null) { "A blit to the back buffer needs a destination rect" }
        require(!mask.depth || (to != null && filter == Filter.NEAREST)) { "Depth blits go target to target with NEAREST" }
        val glFilter = when (filter) {
            Filter.NEAREST -> Gl.NEAREST
            Filter.LINEAR -> Gl.LINEAR
            else -> throw IllegalArgumentException("Blits filter with NEAREST or LINEAR, not $filter")
        }
        api.bindFramebuffer(Gl.READ_FRAMEBUFFER, from.fbo)
        api.bindFramebuffer(Gl.DRAW_FRAMEBUFFER, to?.fbo ?: 0)
        api.blitFramebuffer(
            srcRect?.x ?: 0, srcRect?.y ?: 0,
            srcRect?.let { it.x + it.width } ?: from.width, srcRect?.let { it.y + it.height } ?: from.height,
            dstRect?.x ?: 0, dstRect?.y ?: 0,
            dstRect?.let { it.x + it.width } ?: to!!.width, dstRect?.let { it.y + it.height } ?: to!!.height,
            blitBits(mask), glFilter,
        )
        api.bindFramebuffer(Gl.FRAMEBUFFER, 0)
    }

    fun blitBits(mask: BlitMask): Int =
        (if (mask.color) Gl.COLOR_BUFFER_BIT else 0) or (if (mask.depth) Gl.DEPTH_BUFFER_BIT else 0)
}
