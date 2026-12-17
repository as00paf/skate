package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.glcommon.GlFramebuffer
import com.pafoid.skate.engine.render.rhi.glcommon.GlTarget

/**
 * MSAA uses plain 2D textures: multisampled FBOs need GL extensions this LWJGL configuration does not bind.
 * [msaaSamples] only tells the FrameBuffer when MSAA changes.
 */
internal class GlRenderTarget(
    private val device: OpenGlDevice,
    desc: RenderTargetDesc,
    private val anisotropyAvailable: Boolean,
    val msaaSamples: Int = desc.msaaSamples,
) : RhiRenderTarget, GlTarget {
    override var desc: RenderTargetDesc = desc
        private set
    override val width: Int get() = desc.width
    override val height: Int get() = desc.height

    private val framebuffer = GlFramebuffer(device.api, desc.layered)
    override val fbo: Int get() = framebuffer.fbo
    private var colors: List<GlTexture> = emptyList()
    private var depth: GlTexture? = null
    private var closed = false

    init {
        allocate()
    }

    override fun colorTexture(index: Int): RhiTexture = colors[index]

    override fun depthTexture(): RhiTexture? = depth

    override fun resize(width: Int, height: Int) {
        if (width == desc.width && height == desc.height) return
        desc = desc.copy(width = width, height = height)
        release()
        allocate()
    }

    override fun attachLayer(layer: Int) {
        if (!desc.layered || layer == framebuffer.attachedLayer) return
        require(layer in 0 until desc.layers) { "Layer $layer outside 0..${desc.layers - 1}" }
        framebuffer.attachLayer(layer)
    }

    private fun allocate() {
        colors = desc.colors.indices.map { i -> storage(desc.colorTexture(i)) }
        depth = desc.depthTexture()?.let { storage(it) }
        framebuffer.create(IntArray(colors.size) { colors[it].id }, depth?.id ?: 0, desc)
    }

    private fun storage(texture: TextureDesc) =
        GlTexture(device, texture, anisotropyAvailable).also { it.upload(0, 0, null) }

    private fun release() {
        framebuffer.delete()
        colors.forEach { it.close() }
        depth?.close()
        colors = emptyList()
        depth = null
    }

    override fun close() {
        if (closed) return
        closed = true
        release()
    }
}
