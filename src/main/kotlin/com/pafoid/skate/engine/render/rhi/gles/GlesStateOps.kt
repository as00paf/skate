package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.glcommon.GlCap
import com.pafoid.skate.engine.render.rhi.glcommon.GlStateOps

/** [GlStateOps] on a GL ES context. Without EXT_depth_clamp the clamp lives in the vertex shader ([GlslToGles]). */
internal class GlesStateOps(private val device: GlesDevice) : GlStateOps {
    private val api get() = device.api

    override fun enable(cap: GlCap, on: Boolean) {
        val glCap = when (cap) {
            GlCap.DEPTH_TEST -> Gles.DEPTH_TEST
            GlCap.DEPTH_CLAMP -> if (device.features.depthClamp) Gles.DEPTH_CLAMP_EXT else return
            GlCap.BLEND -> Gles.BLEND
            GlCap.CULL_FACE -> Gles.CULL_FACE
            GlCap.POLYGON_OFFSET_FILL -> Gles.POLYGON_OFFSET_FILL
            GlCap.SCISSOR_TEST -> Gles.SCISSOR_TEST
        }
        if (on) api.enable(glCap) else api.disable(glCap)
    }

    override fun depthFunc(func: CompareFunc) = api.depthFunc(GlesFormats.compare(func))
    override fun depthMask(write: Boolean) = api.depthMask(write)
    override fun blendFunc(srcRgb: BlendFactor, dstRgb: BlendFactor, srcAlpha: BlendFactor, dstAlpha: BlendFactor) =
        api.blendFuncSeparate(GlesFormats.blend(srcRgb), GlesFormats.blend(dstRgb), GlesFormats.blend(srcAlpha), GlesFormats.blend(dstAlpha))
    override fun cullFace(mode: CullMode) = api.cullFace(if (mode == CullMode.FRONT) Gles.FRONT else Gles.BACK)
    override fun polygonOffset(factor: Float, units: Float) = api.polygonOffset(factor, units)
    override fun lineWidth(width: Float) = api.lineWidth(width)
    override fun scissor(x: Int, y: Int, width: Int, height: Int) = api.scissor(x, y, width, height)
}
