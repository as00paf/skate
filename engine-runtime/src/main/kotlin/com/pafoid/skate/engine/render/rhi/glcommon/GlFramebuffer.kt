package com.pafoid.skate.engine.render.rhi.glcommon

import org.joml.Vector2f

/**
 * A framebuffer over texture names, or renderbuffer names when [renderbuffers] (multisampled targets): every color
 * attachment and the depth one, a single layer at a time when [layered]. [create] leaves GL_FRAMEBUFFER unbound and
 * throws when GL reports the framebuffer incomplete.
 */
internal class GlFramebuffer(
    private val api: GlApi,
    private val layered: Boolean,
    private val renderbuffers: Boolean = false,
) {
    var fbo = 0
        private set
    var attachedLayer = 0
        private set

    /** Of sample 0, which a depth blit keeps, from the pixel's centre. */
    val depthSample = Vector2f()
    private var colors = IntArray(0)
    private var depth = 0

    /**
     * [depth] 0: no depth attachment. [label] names the target in the error. glDrawBuffers with one GL_NONE stands in
     * for glDrawBuffer(GL_NONE), which GL ES lacks.
     */
    fun create(colors: IntArray, depth: Int, label: Any, layer: Int = attachedLayer) {
        this.colors = colors
        this.depth = depth
        fbo = api.genFramebuffer()
        api.bindFramebuffer(Gl.FRAMEBUFFER, fbo)
        attachAll(layer)
        when {
            colors.isEmpty() -> {
                api.drawBuffers(intArrayOf(Gl.NONE))
                api.readBuffer(Gl.NONE)
            }
            colors.size > 1 -> api.drawBuffers(IntArray(colors.size) { Gl.COLOR_ATTACHMENT0 + it })
        }
        val status = api.checkFramebufferStatus(Gl.FRAMEBUFFER)
        if (renderbuffers && status == Gl.FRAMEBUFFER_COMPLETE) {
            val (x, y) = api.samplePosition(0)
            depthSample.set(x - PIXEL_HALF, y - PIXEL_HALF)
        }
        api.bindFramebuffer(Gl.FRAMEBUFFER, 0)
        check(status == Gl.FRAMEBUFFER_COMPLETE) { "Framebuffer for $label is not complete. Status: $status" }
    }

    /** Needs [fbo] bound to GL_FRAMEBUFFER. */
    fun attachLayer(layer: Int) {
        if (!layered || layer == attachedLayer) return
        attachAll(layer)
    }

    /** [deleteName] false: the context that owned it is gone. */
    fun delete(deleteName: Boolean = true) {
        if (fbo != 0 && deleteName) api.deleteFramebuffer(fbo)
        fbo = 0
        attachedLayer = 0
    }

    /** The context is gone; the next [create] attaches the same layer again. */
    fun lose() {
        fbo = 0
    }

    private fun attachAll(layer: Int) {
        colors.forEachIndexed { i, id -> attach(Gl.COLOR_ATTACHMENT0 + i, id, layer) }
        if (depth != 0) attach(Gl.DEPTH_ATTACHMENT, depth, layer)
        attachedLayer = layer
    }

    private fun attach(attachment: Int, name: Int, layer: Int) {
        when {
            renderbuffers -> api.framebufferRenderbuffer(Gl.FRAMEBUFFER, attachment, Gl.RENDERBUFFER, name)
            layered -> api.framebufferTextureLayer(Gl.FRAMEBUFFER, attachment, name, 0, layer)
            else -> api.framebufferTexture2D(Gl.FRAMEBUFFER, attachment, Gl.TEXTURE_2D, name, 0)
        }
    }
}

private const val PIXEL_HALF = 0.5f
