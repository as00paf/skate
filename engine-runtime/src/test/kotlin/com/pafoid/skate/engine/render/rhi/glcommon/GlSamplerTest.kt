package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

class GlSamplerTest {
    private val api = mockk<GlApi>(relaxed = true)
    private val target = Gl.TEXTURE_2D

    @Test
    fun First_SetsWrapsAndFilters_ButNoDefaultAnisotropyOrCompare() {
        val sampler = SamplerDesc(Filter.NEAREST, Filter.LINEAR, Wrap.CLAMP_TO_EDGE)
        GlSampler.apply(api, target, TextureType.TEXTURE_2D, sampler, null, anisotropy = true)
        verify { api.texParameteri(target, Gl.TEXTURE_WRAP_S, Gl.CLAMP_TO_EDGE) }
        verify { api.texParameteri(target, Gl.TEXTURE_WRAP_T, Gl.CLAMP_TO_EDGE) }
        verify { api.texParameteri(target, Gl.TEXTURE_MIN_FILTER, Gl.NEAREST) }
        verify { api.texParameteri(target, Gl.TEXTURE_MAG_FILTER, Gl.LINEAR) }
        verify(exactly = 0) { api.texParameteri(target, Gl.TEXTURE_WRAP_R, any()) }
        verify(exactly = 0) { api.texParameterf(any(), any(), any()) }
        verify(exactly = 0) { api.texParameteri(target, Gl.TEXTURE_COMPARE_MODE, any()) }
    }

    @Test
    fun CubesAndArrays_AlsoWrapR() {
        GlSampler.apply(api, Gl.TEXTURE_CUBE_MAP, TextureType.CUBE, SamplerDesc(), null, anisotropy = false)
        verify { api.texParameteri(Gl.TEXTURE_CUBE_MAP, Gl.TEXTURE_WRAP_R, Gl.REPEAT) }
    }

    @Test
    fun Change_SetsOnlyWhatDiffers() {
        val previous = SamplerDesc()
        val sharper = previous.copy(anisotropy = 8f)
        GlSampler.apply(api, target, TextureType.TEXTURE_2D, sharper, previous, anisotropy = true)
        verify { api.texParameterf(target, Gl.TEXTURE_MAX_ANISOTROPY, 8f) }
        verify(exactly = 0) { api.texParameteri(any(), any(), any()) }
    }

    @Test
    fun Anisotropy_IsSkippedWhenTheDriverLacksIt() {
        GlSampler.apply(api, target, TextureType.TEXTURE_2D, SamplerDesc(anisotropy = 8f), null, anisotropy = false)
        verify(exactly = 0) { api.texParameterf(any(), any(), any()) }
    }

    @Test
    fun CompareOnAndOff_SetsTheModeAndRefreshesTheFilters() {
        val filters = GlFilterMap { _, compare -> if (compare) Gl.LINEAR else Gl.NEAREST }
        val plain = SamplerDesc()
        val shadow = plain.copy(compare = CompareFunc.LESS_EQUAL)

        GlSampler.apply(api, target, TextureType.TEXTURE_2D, shadow, plain, anisotropy = false, filters = filters)
        verify { api.texParameteri(target, Gl.TEXTURE_COMPARE_MODE, Gl.COMPARE_REF_TO_TEXTURE) }
        verify { api.texParameteri(target, Gl.TEXTURE_COMPARE_FUNC, Gl.LEQUAL) }
        verify { api.texParameteri(target, Gl.TEXTURE_MIN_FILTER, Gl.LINEAR) }

        GlSampler.apply(api, target, TextureType.TEXTURE_2D, plain, shadow, anisotropy = false, filters = filters)
        verify { api.texParameteri(target, Gl.TEXTURE_COMPARE_MODE, Gl.NONE) }
        verify { api.texParameteri(target, Gl.TEXTURE_MAG_FILTER, Gl.NEAREST) }
    }
}
