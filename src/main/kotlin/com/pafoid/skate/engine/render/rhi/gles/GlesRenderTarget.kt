package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc

/**
 * A framebuffer object with its attachment textures; a layered target attaches one layer at a time ([attachLayer],
 * called by `beginPass`). After a context loss, [restore] rebuilds the same texture objects (callers may hold them)
 * and the framebuffer; their contents are undefined until rendered again. No MSAA, like the GL 3.3 backend.
 */
internal class GlesRenderTarget(private val device: GlesDevice, desc: RenderTargetDesc) : RhiRenderTarget, GlesObject {
    private val api get() = device.api

    override var desc: RenderTargetDesc = desc
        private set
    override val width: Int get() = desc.width
    override val height: Int get() = desc.height

    var fbo = 0
        private set
    private var colors: List<GlesTexture> = emptyList()
    private var depth: GlesTexture? = null
    private var attachedLayer = 0
    private var closed = false

    /** Restored after a context loss and not rendered into since: its attachments hold nothing. */
    var contentsLost = false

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

    override fun lose() {
        fbo = 0
        colors.forEach { it.lose() }
        depth?.lose()
    }

    override fun restore() {
        colors.forEach { it.restore() }
        depth?.restore()
        createFramebuffer()
        contentsLost = true
    }

    private fun allocate() {
        colors = desc.colors.indices.map { i -> attachmentTexture(desc.colorTexture(i)) }
        depth = desc.depthTexture()?.let(::attachmentTexture)
        createFramebuffer()
    }

    private fun attachmentTexture(textureDesc: TextureDesc) =
        GlesTexture(device, textureDesc, retainContents = false, attachment = true).also {
            it.owner = this
            it.upload(0, 0, null)
        }

    private fun createFramebuffer() {
        fbo = api.genFramebuffer()
        api.bindFramebuffer(Gles.FRAMEBUFFER, fbo)
        attachAll(attachedLayer)
        when {
            colors.isEmpty() -> {
                api.drawBuffers(intArrayOf(Gles.NONE))
                api.readBuffer(Gles.NONE)
            }
            colors.size > 1 -> api.drawBuffers(IntArray(colors.size) { Gles.COLOR_ATTACHMENT0 + it })
        }
        val status = api.checkFramebufferStatus(Gles.FRAMEBUFFER)
        api.bindFramebuffer(Gles.FRAMEBUFFER, 0)
        check(status == Gles.FRAMEBUFFER_COMPLETE) { "Framebuffer for $desc is not complete. Status: $status" }
    }

    /** Needs [fbo] bound to GL_FRAMEBUFFER. */
    private fun attachAll(layer: Int) {
        colors.forEachIndexed { i, t -> attach(Gles.COLOR_ATTACHMENT0 + i, t, layer) }
        depth?.let { attach(Gles.DEPTH_ATTACHMENT, it, layer) }
        attachedLayer = layer
    }

    private fun attach(attachment: Int, texture: GlesTexture, layer: Int) {
        if (desc.layered) api.framebufferTextureLayer(Gles.FRAMEBUFFER, attachment, texture.id, 0, layer)
        else api.framebufferTexture2D(Gles.FRAMEBUFFER, attachment, Gles.TEXTURE_2D, texture.id, 0)
    }

    private fun release() {
        if (fbo != 0 && !device.isContextLost) api.deleteFramebuffer(fbo)
        fbo = 0
        colors.forEach { it.close() }
        depth?.close()
        colors = emptyList()
        depth = null
        attachedLayer = 0
    }

    override fun close() {
        if (closed) return
        closed = true
        device.unregister(this)
        release()
    }
}
