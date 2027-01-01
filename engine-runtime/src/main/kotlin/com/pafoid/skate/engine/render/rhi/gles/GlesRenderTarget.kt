package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.glcommon.GlFramebuffer
import com.pafoid.skate.engine.render.rhi.glcommon.GlRenderbuffers
import com.pafoid.skate.engine.render.rhi.glcommon.GlTarget
import org.joml.Vector2fc

/**
 * A layered target attaches one layer at a time ([attachLayer], from `beginPass`). [restore] keeps the same texture
 * objects (callers may hold them), with undefined contents. Multisampled attachments
 * are renderbuffers, which have no texture to sample.
 */
internal class GlesRenderTarget(
    private val device: GlesDevice,
    desc: RenderTargetDesc,
) : RhiRenderTarget, GlesObject, GlTarget {
    override var desc: RenderTargetDesc = desc
        private set
    override val width: Int get() = desc.width
    override val height: Int get() = desc.height
    override val depthSample: Vector2fc get() = framebuffer.depthSample

    private val framebuffer = GlFramebuffer(device.api, desc.layered, desc.multisampled)
    private val samples = GlRenderbuffers(device.api) {
        GlesFormats.texture(it, attachment = true, features = device.features).internal
    }
    override val fbo: Int get() = framebuffer.fbo
    private var colors: List<GlesTexture> = emptyList()
    private var depth: GlesTexture? = null
    private var closed = false

    var contentsLost = false

    init {
        allocate()
    }

    override fun colorTexture(index: Int): RhiTexture = colors[index]

    override fun depthTexture(): RhiTexture? = depth

    fun colorFormat(index: Int): Int = colors[index].internalFormat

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

    override fun lose() {
        framebuffer.lose()
        samples.delete(deleteNames = false)
        colors.forEach { it.lose() }
        depth?.lose()
    }

    override fun restore() {
        colors.forEach { it.restore() }
        depth?.restore()
        allocate()
        contentsLost = true
    }

    /** Keeps the textures it already has. */
    private fun allocate() {
        if (desc.multisampled) {
            samples.allocate(desc)
            framebuffer.create(samples.colors, samples.depth, desc)
            return
        }
        fun attachment(textureDesc: TextureDesc) =
            GlesTexture(device, textureDesc, retainContents = false, attachment = true).also {
                it.owner = this
                it.upload(0, 0, null)
            }
        if (colors.isEmpty() && depth == null) {
            colors = desc.colors.indices.map { i -> attachment(desc.colorTexture(i)) }
            depth = desc.depthTexture()?.let(::attachment)
        }
        framebuffer.create(IntArray(colors.size) { colors[it].id }, depth?.id ?: 0, desc)
    }

    private fun release() {
        framebuffer.delete(deleteName = !device.isContextLost)
        samples.delete(deleteNames = !device.isContextLost)
        colors.forEach { it.close() }
        depth?.close()
        colors = emptyList()
        depth = null
    }

    override fun close() {
        if (closed) return
        closed = true
        device.unregister(this)
        release()
    }
}
