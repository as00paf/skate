package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.CullMode
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

class GlApiStateOpsTest {
    private val api = mockk<GlApi>(relaxed = true)

    @Test
    fun Enable_MapsEachCapToItsGlValue() {
        val ops = GlApiStateOps(api)
        ops.enable(GlCap.DEPTH_TEST, true)
        ops.enable(GlCap.SCISSOR_TEST, false)
        ops.enable(GlCap.DEPTH_CLAMP, true)
        verify { api.enable(Gl.DEPTH_TEST) }
        verify { api.disable(Gl.SCISSOR_TEST) }
        verify { api.enable(Gl.DEPTH_CLAMP) }
    }

    @Test
    fun DepthClamp_WithoutNativeSupport_MakesNoCall() {
        var native = false
        val ops = GlApiStateOps(api) { native }
        ops.enable(GlCap.DEPTH_CLAMP, true)
        ops.enable(GlCap.DEPTH_CLAMP, false)
        verify(exactly = 0) { api.enable(any()) }
        verify(exactly = 0) { api.disable(any()) }
        native = true
        ops.enable(GlCap.DEPTH_CLAMP, true)
        verify { api.enable(Gl.DEPTH_CLAMP) }
    }

    @Test
    fun FunctionsAndFactors_PassTheirGlValues() {
        val ops = GlApiStateOps(api)
        ops.depthFunc(CompareFunc.GREATER_EQUAL)
        ops.blendFunc(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO)
        ops.cullFace(CullMode.FRONT)
        verify { api.depthFunc(Gl.GEQUAL) }
        verify { api.blendFuncSeparate(Gl.SRC_ALPHA, Gl.ONE_MINUS_SRC_ALPHA, Gl.ONE, Gl.ZERO) }
        verify { api.cullFace(Gl.FRONT) }
    }
}
