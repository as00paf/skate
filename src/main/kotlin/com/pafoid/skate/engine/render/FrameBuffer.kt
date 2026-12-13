package com.pafoid.skate.engine.render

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
 * @param msaaSamples 0 = disabled; defaults to [MsaaSettings.samples] at creation time.
 */
class FrameBuffer(
    width: Int,
    height: Int,
    private val msaaSamples: Int = MsaaSettings.samples,
    private val device: () -> RhiDevice = RhiContext::require,
) {
    var width: Int = width
        private set
    var height: Int = height
        private set

    private var renderTarget: RhiRenderTarget? = null

    /** [initialize] first. */
    val target: RhiRenderTarget get() = checkNotNull(renderTarget) { "FrameBuffer is not initialized" }

    fun initialize() {
        renderTarget?.close()
        renderTarget = device().createRenderTarget(desc(width, height, msaaSamples))
    }

    /** No-op when the size is unchanged. */
    fun resize(width: Int, height: Int) {
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        renderTarget?.resize(width, height) ?: initialize()
    }

    /** True when the sample count changed and the target was recreated. */
    fun setMsaaSamples(samples: Int): Boolean {
        if (samples == msaaSamples) return false
        renderTarget?.close()
        renderTarget = device().createRenderTarget(desc(width, height, samples))
        return true
    }

    /** For ImGui and draw code outside the RHI. */
    fun getTextureId(): Int = renderTarget?.colorTexture()?.nativeHandle?.toInt() ?: 0

    fun getDepthTextureId(): Int = renderTarget?.depthTexture()?.nativeHandle?.toInt() ?: 0

    fun destroy() {
        renderTarget?.close()
        renderTarget = null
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
