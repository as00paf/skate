package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.render.rhi.BlitMask
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap

/**
 * RGBA8 colour (post-processing, the editor viewport) plus DEPTH32F depth (SSAO). Allocated by [initialize].
 *
 * With [setMsaaSamples] the scene passes draw into a multisampled twin, [sceneTarget], and the next read of [target]
 * resolves it. Post-processing and everything after it draw into [target] itself, one sample per pixel.
 */
class FrameBuffer(
    width: Int,
    height: Int,
    private val device: () -> RhiDevice = RhiContext::require,
) {
    var width: Int = width
        private set
    var height: Int = height
        private set

    private var renderTarget: RhiRenderTarget? = null
    private var multisampled: RhiRenderTarget? = null

    /** [multisampled] holds a picture [renderTarget] does not have yet. */
    private var unresolved = false

    /** [initialize] first. Resolves the scene, so read it outside a pass. */
    val target: RhiRenderTarget
        get() {
            val single = checkNotNull(renderTarget) { "FrameBuffer is not initialized" }
            if (unresolved) resolve(single)
            return single
        }

    /** Where the passes before post-processing draw: [target] itself without MSAA. */
    val sceneTarget: RhiRenderTarget
        get() {
            val samples = multisampled ?: return target
            unresolved = true
            return samples
        }

    fun initialize() {
        renderTarget?.close()
        renderTarget = device().createRenderTarget(desc(width, height))
    }

    private fun resolve(single: RhiRenderTarget) {
        unresolved = false
        val samples = multisampled ?: return
        val cmd = device().commandList()
        cmd.setScissor(null)
        cmd.blit(samples, single, filter = Filter.NEAREST, mask = BlitMask.COLOR_DEPTH)
    }

    /** No-op when the size is unchanged. */
    fun resize(width: Int, height: Int) {
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        renderTarget?.resize(width, height) ?: initialize()
        multisampled?.resize(width, height)
    }

    /** 0 and 1 are off; capped at what the device can do. [target] stays the same object. */
    fun setMsaaSamples(samples: Int) {
        val wanted = minOf(samples, device().caps.maxSamples).takeIf { it > 1 } ?: 0
        if (wanted == (multisampled?.desc?.msaaSamples ?: 0)) return
        multisampled?.close()
        multisampled = if (wanted == 0) null else device().createRenderTarget(desc(width, height, wanted))
        unresolved = false
    }

    /** For ImGui and draw code outside the RHI. */
    fun getTextureId(): Int = if (renderTarget == null) 0 else target.colorTexture().nativeHandle.toInt()

    fun getDepthTextureId(): Int = if (renderTarget == null) 0 else target.depthTexture()?.nativeHandle?.toInt() ?: 0

    fun destroy() {
        renderTarget?.close()
        renderTarget = null
        multisampled?.close()
        multisampled = null
        unresolved = false
    }

    companion object {
        fun desc(width: Int, height: Int, msaaSamples: Int = 0) = RenderTargetDesc(
            width, height,
            colors = listOf(PixelFormat.RGBA8),
            depth = PixelFormat.DEPTH32F,
            colorSampler = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.REPEAT),
            depthSampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.REPEAT),
            msaaSamples = msaaSamples,
        )
    }
}
