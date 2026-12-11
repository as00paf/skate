package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap

/**
 * One layer per cascade or per spot light / point light cube face. Hardware depth comparison with linear filtering, so
 * every tap is a 2x2 bilinear PCF sample. Storage is (re)allocated by [ensure] when the quality tier changes, never per
 * frame.
 */
class ShadowMap(
    resolution: Int = 2048,
    layers: Int = 1,
    private val device: () -> RhiDevice = RhiContext::require,
) {
    var resolution: Int = resolution
        private set
    var layers: Int = layers
        private set

    val width: Int get() = resolution
    val height: Int get() = resolution

    /** Null until [ensure]. */
    var target: RhiRenderTarget? = null
        private set

    fun getDepthTextureId(): Int = target?.depthTexture()?.nativeHandle?.toInt() ?: 0

    fun isInitialized(): Boolean = target != null

    /** Clamped to the device's limits. Returns true when it reallocated. */
    fun ensure(resolution: Int, layers: Int): Boolean {
        val caps = device().caps
        val res = minOf(resolution, caps.maxTextureSize)
        val count = minOf(layers.coerceAtLeast(1), caps.maxArrayLayers)
        if (target != null && res == this.resolution && count == this.layers) return false
        this.resolution = res
        this.layers = count
        target?.close()
        target = device().createRenderTarget(desc(res, count))
        return true
    }

    fun destroy() {
        target?.close()
        target = null
    }

    companion object {
        fun desc(resolution: Int, layers: Int) = RenderTargetDesc(
            resolution, resolution,
            colors = emptyList(),
            depth = PixelFormat.DEPTH32F,
            layers = layers,
            layered = true,
            depthSampler = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.CLAMP_TO_EDGE, compare = CompareFunc.LESS_EQUAL),
        )
    }
}
