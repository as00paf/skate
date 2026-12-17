package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.rhi.glcommon.GlApi
import com.pafoid.skate.engine.render.rhi.glcommon.GlCap
import com.pafoid.skate.engine.render.rhi.glcommon.GlStateOps

/** The desktop [GlStateOps] over [GlApi]. */
internal class OpenGlStateOps(private val api: GlApi) : GlStateOps {
    override fun enable(cap: GlCap, on: Boolean) {
        val glCap = when (cap) {
            GlCap.DEPTH_TEST -> Gl.DEPTH_TEST
            GlCap.DEPTH_CLAMP -> Gl.DEPTH_CLAMP
            GlCap.BLEND -> Gl.BLEND
            GlCap.CULL_FACE -> Gl.CULL_FACE
            GlCap.POLYGON_OFFSET_FILL -> Gl.POLYGON_OFFSET_FILL
            GlCap.SCISSOR_TEST -> Gl.SCISSOR_TEST
        }
        if (on) api.enable(glCap) else api.disable(glCap)
    }

    override fun depthFunc(func: CompareFunc) = api.depthFunc(GlFormats.compare(func))
    override fun depthMask(write: Boolean) = api.depthMask(write)
    override fun blendFunc(srcRgb: BlendFactor, dstRgb: BlendFactor, srcAlpha: BlendFactor, dstAlpha: BlendFactor) =
        api.blendFuncSeparate(
            GlFormats.blend(srcRgb), GlFormats.blend(dstRgb), GlFormats.blend(srcAlpha), GlFormats.blend(dstAlpha),
        )
    override fun cullFace(mode: CullMode) = api.cullFace(if (mode == CullMode.FRONT) Gl.FRONT else Gl.BACK)
    override fun polygonOffset(factor: Float, units: Float) = api.polygonOffset(factor, units)
    override fun lineWidth(width: Float) = api.lineWidth(width)
    override fun scissor(x: Int, y: Int, width: Int, height: Int) = api.scissor(x, y, width, height)
}
