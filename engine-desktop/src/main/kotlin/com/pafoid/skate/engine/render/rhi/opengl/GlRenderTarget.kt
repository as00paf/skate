package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.glcommon.GlFramebuffer
import com.pafoid.skate.engine.render.rhi.glcommon.GlRenderbuffers
import com.pafoid.skate.engine.render.rhi.glcommon.GlTarget
import org.joml.Vector2fc

/** Multisampled attachments are renderbuffers, which have no texture to sample. */
internal class GlRenderTarget(
    private val device: OpenGlDevice,
    desc: RenderTargetDesc,
    private val anisotropyAvailable: Boolean,
) : RhiRenderTarget, GlTarget {
    override var desc: RenderTargetDesc = desc
        private set
    override val width: Int get() = desc.width
    override val height: Int get() = desc.height
    override val depthSample: Vector2fc get() = framebuffer.depthSample

    private val framebuffer = GlFramebuffer(device.api, desc.layered, desc.multisampled)
    private val samples = GlRenderbuffers(device.api) { GlFormats.texture(it).first }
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
        if (desc.multisampled) {
            samples.allocate(desc)
            framebuffer.create(samples.colors, samples.depth, desc)
            return
        }
        colors = desc.colors.indices.map { i -> storage(desc.colorTexture(i)) }
        depth = desc.depthTexture()?.let { storage(it) }
        framebuffer.create(IntArray(colors.size) { colors[it].id }, depth?.id ?: 0, desc)
    }

    private fun storage(texture: TextureDesc) =
        GlTexture(device, texture, anisotropyAvailable).also { it.upload(0, 0, null) }

    private fun release() {
        framebuffer.delete()
        samples.delete()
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
