package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc

/** The multisampled attachments of a target. [internalFormat] must be the resolve target's: GL ES requires a match. */
internal class GlRenderbuffers(private val api: GlApi, private val internalFormat: (PixelFormat) -> Int) {
    var colors = IntArray(0)
        private set
    var depth = 0
        private set

    fun allocate(desc: RenderTargetDesc) {
        colors = IntArray(desc.colors.size) { storage(desc, desc.colors[it]) }
        depth = desc.depth?.let { storage(desc, it) } ?: 0
        api.bindRenderbuffer(Gl.RENDERBUFFER, 0)
    }

    /** [deleteNames] false: the context that owned them is gone. */
    fun delete(deleteNames: Boolean = true) {
        if (deleteNames) {
            colors.forEach(api::deleteRenderbuffer)
            if (depth != 0) api.deleteRenderbuffer(depth)
        }
        colors = IntArray(0)
        depth = 0
    }

    private fun storage(desc: RenderTargetDesc, format: PixelFormat): Int {
        val name = api.genRenderbuffer()
        api.bindRenderbuffer(Gl.RENDERBUFFER, name)
        api.renderbufferStorageMultisample(
            Gl.RENDERBUFFER, desc.msaaSamples, internalFormat(format), desc.width, desc.height,
        )
        return name
    }
}
