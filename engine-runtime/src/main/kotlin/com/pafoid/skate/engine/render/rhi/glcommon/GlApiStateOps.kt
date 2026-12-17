package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.CullMode

/**
 * [GlStateOps] over [GlApi]. Without native depth clamp ([depthClamp] false, GL ES without EXT_depth_clamp) the cap is
 * skipped: the vertex shader clamps instead.
 */
internal class GlApiStateOps(
    private val api: GlApi,
    private val depthClamp: () -> Boolean = { true },
) : GlStateOps {
    override fun enable(cap: GlCap, on: Boolean) {
        val glCap = when (cap) {
            GlCap.DEPTH_TEST -> Gl.DEPTH_TEST
            GlCap.DEPTH_CLAMP -> if (depthClamp()) Gl.DEPTH_CLAMP else return
            GlCap.BLEND -> Gl.BLEND
            GlCap.CULL_FACE -> Gl.CULL_FACE
            GlCap.POLYGON_OFFSET_FILL -> Gl.POLYGON_OFFSET_FILL
            GlCap.SCISSOR_TEST -> Gl.SCISSOR_TEST
        }
        if (on) api.enable(glCap) else api.disable(glCap)
    }

    override fun depthFunc(func: CompareFunc) = api.depthFunc(GlEnums.compare(func))
    override fun depthMask(write: Boolean) = api.depthMask(write)
    override fun blendFunc(srcRgb: BlendFactor, dstRgb: BlendFactor, srcAlpha: BlendFactor, dstAlpha: BlendFactor) =
        api.blendFuncSeparate(
            GlEnums.blend(srcRgb), GlEnums.blend(dstRgb), GlEnums.blend(srcAlpha), GlEnums.blend(dstAlpha),
        )
    override fun cullFace(mode: CullMode) = api.cullFace(if (mode == CullMode.FRONT) Gl.FRONT else Gl.BACK)
    override fun polygonOffset(factor: Float, units: Float) = api.polygonOffset(factor, units)
    override fun lineWidth(width: Float) = api.lineWidth(width)
    override fun scissor(x: Int, y: Int, width: Int, height: Int) = api.scissor(x, y, width, height)
}
