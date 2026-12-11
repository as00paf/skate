package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.glcommon.GlCap
import com.pafoid.skate.engine.render.rhi.glcommon.GlStateCache
import com.pafoid.skate.engine.render.rhi.glcommon.GlStateOps
import org.lwjgl.opengl.GL11.GL_BACK
import org.lwjgl.opengl.GL11.GL_BLEND
import org.lwjgl.opengl.GL11.GL_CULL_FACE
import org.lwjgl.opengl.GL11.GL_DEPTH_TEST
import org.lwjgl.opengl.GL11.GL_FRONT
import org.lwjgl.opengl.GL11.GL_POLYGON_OFFSET_FILL
import org.lwjgl.opengl.GL11.GL_SCISSOR_TEST
import org.lwjgl.opengl.GL11.glCullFace
import org.lwjgl.opengl.GL11.glDepthFunc
import org.lwjgl.opengl.GL11.glDepthMask
import org.lwjgl.opengl.GL11.glDisable
import org.lwjgl.opengl.GL11.glEnable
import org.lwjgl.opengl.GL11.glLineWidth
import org.lwjgl.opengl.GL11.glPolygonOffset
import org.lwjgl.opengl.GL11.glScissor
import org.lwjgl.opengl.GL14.glBlendFuncSeparate
import org.lwjgl.opengl.GL32.GL_DEPTH_CLAMP

/** [GlStateOps] on the current LWJGL context. */
internal object LwjglStateOps : GlStateOps {
    override fun enable(cap: GlCap, on: Boolean) {
        val glCap = when (cap) {
            GlCap.DEPTH_TEST -> GL_DEPTH_TEST
            GlCap.DEPTH_CLAMP -> GL_DEPTH_CLAMP
            GlCap.BLEND -> GL_BLEND
            GlCap.CULL_FACE -> GL_CULL_FACE
            GlCap.POLYGON_OFFSET_FILL -> GL_POLYGON_OFFSET_FILL
            GlCap.SCISSOR_TEST -> GL_SCISSOR_TEST
        }
        if (on) glEnable(glCap) else glDisable(glCap)
    }

    override fun depthFunc(func: CompareFunc) = glDepthFunc(GlFormats.compare(func))
    override fun depthMask(write: Boolean) = glDepthMask(write)
    override fun blendFunc(srcRgb: BlendFactor, dstRgb: BlendFactor, srcAlpha: BlendFactor, dstAlpha: BlendFactor) =
        glBlendFuncSeparate(GlFormats.blend(srcRgb), GlFormats.blend(dstRgb), GlFormats.blend(srcAlpha), GlFormats.blend(dstAlpha))
    override fun cullFace(mode: CullMode) = glCullFace(if (mode == CullMode.FRONT) GL_FRONT else GL_BACK)
    override fun polygonOffset(factor: Float, units: Float) = glPolygonOffset(factor, units)
    override fun lineWidth(width: Float) = glLineWidth(width)
    override fun scissor(x: Int, y: Int, width: Int, height: Int) = glScissor(x, y, width, height)
}

/** The state cache of the (single) GL context. */
internal object GlState {
    val cache = GlStateCache(LwjglStateOps)
}
