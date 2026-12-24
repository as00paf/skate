package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.BlitMask
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.TextureType

/** What a pass or a blit needs of a render target. */
internal interface GlTarget {
    val fbo: Int
    val width: Int
    val height: Int

    /** Called with [fbo] bound to GL_FRAMEBUFFER. */
    fun attachLayer(layer: Int)
}

/**
 * The command-list calls both GL backends make the same way. One per context: it keeps the topology of the current
 * pipeline ([mode]) and the clear depth GL holds.
 */
internal class GlPassOps(private val api: GlApi, private val state: GlStateCache) {
    var mode = Gl.TRIANGLES
    private var clearDepth = 1f

    /** A new context has GL's default clear depth. */
    fun reset() {
        clearDepth = 1f
    }

    fun draw(vertexCount: Int, firstVertex: Int, instances: Int) {
        if (instances == 1) {
            api.drawArrays(mode, firstVertex, vertexCount)
        } else {
            api.drawArraysInstanced(mode, firstVertex, vertexCount, instances)
        }
        EngineStats.drawCalls.incrementAndGet()
    }

    fun drawIndexed(indexCount: Int, firstIndex: Int, instances: Int) {
        val offset = firstIndex.toLong() * Int.SIZE_BYTES
        if (instances == 1) {
            api.drawElements(mode, indexCount, Gl.UNSIGNED_INT, offset)
        } else {
            api.drawElementsInstanced(mode, indexCount, Gl.UNSIGNED_INT, offset, instances)
        }
        EngineStats.drawCalls.incrementAndGet()
    }

    /** [size] < 0: from [offset] to the end of the [bufferSize]-byte buffer. */
    fun setUniformBuffer(binding: Int, buffer: Int, bufferSize: Long, offset: Long, size: Long) {
        if (offset == 0L && size < 0) {
            api.bindBufferBase(Gl.UNIFORM_BUFFER, binding, buffer)
        } else {
            api.bindBufferRange(Gl.UNIFORM_BUFFER, binding, buffer, offset, if (size < 0) bufferSize - offset else size)
        }
    }

    fun beginPass(target: GlTarget?, layer: Int, clear: ClearValues?, viewport: IntRect?) {
        api.bindFramebuffer(Gl.FRAMEBUFFER, target?.fbo ?: 0)
        target?.attachLayer(layer)
        when {
            viewport != null -> api.viewport(viewport.x, viewport.y, viewport.width, viewport.height)
            target != null -> api.viewport(0, 0, target.width, target.height)
            else -> throw IllegalArgumentException("A back buffer pass needs a viewport")
        }
        if (clear != null) clear(clear)
    }

    /**
     * Like a Vulkan load op: whole attachment, whatever the scissor and depth-write state. Depth writes stay on
     * afterwards: every draw sets its own with its pipeline.
     */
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
            state.setDepthWrite(true)
            mask = mask or Gl.DEPTH_BUFFER_BIT
        }
        if (mask == 0) return
        state.disableScissor()
        api.clear(mask)
    }

    fun endPass() {
        api.bindFramebuffer(Gl.FRAMEBUFFER, 0)
    }

    @Suppress("LongParameterList") // RhiCommandList.blit's own parameters
    fun blit(from: GlTarget, to: GlTarget?, srcRect: IntRect?, dstRect: IntRect?, filter: Filter, mask: BlitMask) {
        require(dstRect != null || to != null) { "A blit to the back buffer needs a destination rect" }
        require(!mask.depth || (to != null && filter == Filter.NEAREST)) {
            "Depth blits go target to target with NEAREST"
        }
        val glFilter = when (filter) {
            Filter.NEAREST -> Gl.NEAREST
            Filter.LINEAR -> Gl.LINEAR
            else -> throw IllegalArgumentException("Blits filter with NEAREST or LINEAR, not $filter")
        }
        val dstWidth = to?.width ?: 0
        val dstHeight = to?.height ?: 0
        api.bindFramebuffer(Gl.READ_FRAMEBUFFER, from.fbo)
        api.bindFramebuffer(Gl.DRAW_FRAMEBUFFER, to?.fbo ?: 0)
        api.blitFramebuffer(
            x0(srcRect), y0(srcRect), x1(srcRect, from.width), y1(srcRect, from.height),
            x0(dstRect), y0(dstRect), x1(dstRect, dstWidth), y1(dstRect, dstHeight),
            blitBits(mask), glFilter,
        )
        api.bindFramebuffer(Gl.FRAMEBUFFER, 0)
    }

    companion object {
        /** [BindingCache] texture kinds, indexed like [TEXTURE_TARGETS]. */
        const val KIND_2D = 0
        const val KIND_2D_ARRAY = 1
        const val KIND_CUBE = 2
        const val KIND_3D = 3
        private val TEXTURE_TARGETS = intArrayOf(Gl.TEXTURE_2D, Gl.TEXTURE_2D_ARRAY, Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_3D)

        fun textureKind(type: TextureType): Int = when (type) {
            TextureType.TEXTURE_2D -> KIND_2D
            TextureType.TEXTURE_2D_ARRAY -> KIND_2D_ARRAY
            TextureType.CUBE -> KIND_CUBE
            TextureType.TEXTURE_3D -> KIND_3D
        }

        fun blitBits(mask: BlitMask): Int =
            (if (mask.color) Gl.COLOR_BUFFER_BIT else 0) or (if (mask.depth) Gl.DEPTH_BUFFER_BIT else 0)

        /** A context's [BindingCache]: texture kinds are the ones of [textureKind]. */
        fun bindings(api: GlApi) = BindingCache(
            glBindVao = { api.bindVertexArray(it) },
            glActiveTexture = { api.activeTexture(Gl.TEXTURE0 + it) },
            glBindTexture = { kind, id -> api.bindTexture(TEXTURE_TARGETS[kind], id) },
            onStateChange = { EngineStats.stateChanges.incrementAndGet() },
        )

        private fun x0(rect: IntRect?) = rect?.x ?: 0
        private fun y0(rect: IntRect?) = rect?.y ?: 0
        private fun x1(rect: IntRect?, whole: Int) = if (rect == null) whole else rect.x + rect.width
        private fun y1(rect: IntRect?, whole: Int) = if (rect == null) whole else rect.y + rect.height
    }
}
