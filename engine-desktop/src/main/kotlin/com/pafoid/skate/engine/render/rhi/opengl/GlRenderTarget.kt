package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.glcommon.Gl

/**
 * MSAA uses plain 2D textures: multisampled FBOs need GL extensions this LWJGL configuration does not bind.
 * [msaaSamples] only tells the FrameBuffer when MSAA changes.
 */
internal class GlRenderTarget(
    private val device: OpenGlDevice,
    desc: RenderTargetDesc,
    private val anisotropyAvailable: Boolean,
    val msaaSamples: Int = desc.msaaSamples,
) : RhiRenderTarget {
    override var desc: RenderTargetDesc = desc
        private set
    override val width: Int get() = desc.width
    override val height: Int get() = desc.height

    private val api = device.api
    var fbo = 0
        private set
    private var colors: List<GlTexture> = emptyList()
    private var depth: GlTexture? = null
    private var attachedLayer = 0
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

    fun attachLayer(layer: Int) {
        if (!desc.layered || layer == attachedLayer) return
        require(layer in 0 until desc.layers) { "Layer $layer outside 0..${desc.layers - 1}" }
        attachAll(layer)
    }

    private fun allocate() {
        colors = desc.colors.indices.map { i -> storage(desc.colorTexture(i)) }
        depth = desc.depthTexture()?.let { storage(it) }

        fbo = api.genFramebuffer()
        api.bindFramebuffer(Gl.FRAMEBUFFER, fbo)
        attachAll(0)
        when {
            colors.isEmpty() -> {
                // glDrawBuffers with one GL_NONE is glDrawBuffer(GL_NONE), which GL ES lacks
                api.drawBuffers(intArrayOf(Gl.NONE))
                api.readBuffer(Gl.NONE)
            }
            colors.size > 1 -> api.drawBuffers(IntArray(colors.size) { Gl.COLOR_ATTACHMENT0 + it })
        }
        val status = api.checkFramebufferStatus(Gl.FRAMEBUFFER)
        api.bindFramebuffer(Gl.FRAMEBUFFER, 0)
        check(status == Gl.FRAMEBUFFER_COMPLETE) { "Framebuffer for $desc is not complete. Status: $status" }
    }

    private fun storage(texture: TextureDesc) =
        GlTexture(device, texture, anisotropyAvailable).also { it.upload(0, 0, null) }

    /** Needs [fbo] bound to GL_FRAMEBUFFER. */
    private fun attachAll(layer: Int) {
        colors.forEachIndexed { i, t -> attach(Gl.COLOR_ATTACHMENT0 + i, t, layer) }
        depth?.let { attach(Gl.DEPTH_ATTACHMENT, it, layer) }
        attachedLayer = layer
    }

    private fun attach(attachment: Int, texture: GlTexture, layer: Int) {
        if (desc.layered) {
            api.framebufferTextureLayer(Gl.FRAMEBUFFER, attachment, texture.id, 0, layer)
        } else {
            api.framebufferTexture2D(Gl.FRAMEBUFFER, attachment, Gl.TEXTURE_2D, texture.id, 0)
        }
    }

    private fun release() {
        if (fbo != 0) api.deleteFramebuffer(fbo)
        fbo = 0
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
