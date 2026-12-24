package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.vulkan.SpirvReflection.Descriptor
import com.pafoid.skate.engine.render.rhi.vulkan.SpirvReflection.DescriptorKind
import com.pafoid.skate.engine.render.rhi.vulkan.SpirvReflection.ImageDim
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DescriptorCompatibilityTest {
    private fun sampler(dim: ImageDim, shadow: Boolean) = Descriptor(0, "u", DescriptorKind.COMBINED_IMAGE_SAMPLER, dim = dim, depth = shadow)
    private fun ok(type: TextureType, isDepth: Boolean, compares: Boolean, d: Descriptor) = samplerCompatible(type, isDepth, compares, d)

    @Test
    fun PlainSampler_ReadsColour() {
        assertTrue(ok(TextureType.TEXTURE_2D, isDepth = false, compares = false, sampler(ImageDim.D2, shadow = false)))
    }

    @Test
    fun PlainSampler_ReadsDepthWithoutCompare() {
        assertTrue(ok(TextureType.TEXTURE_2D, isDepth = true, compares = false, sampler(ImageDim.D2, shadow = false)))
    }

    @Test
    fun PlainSampler_RejectsDepthWithCompare() {
        assertFalse(ok(TextureType.TEXTURE_2D, isDepth = true, compares = true, sampler(ImageDim.D2, shadow = false)))
    }

    @Test
    fun ShadowSampler_NeedsDepth() {
        assertTrue(ok(TextureType.TEXTURE_2D_ARRAY, isDepth = true, compares = true, sampler(ImageDim.D2_ARRAY, shadow = true)))
        assertFalse(ok(TextureType.TEXTURE_2D_ARRAY, isDepth = false, compares = false, sampler(ImageDim.D2_ARRAY, shadow = true)))
    }

    @Test
    fun DimensionMustMatch() {
        assertFalse(ok(TextureType.CUBE, isDepth = false, compares = false, sampler(ImageDim.D2, shadow = false)))
        assertFalse(ok(TextureType.TEXTURE_2D, isDepth = true, compares = true, sampler(ImageDim.D2_ARRAY, shadow = true)))
        val volume = sampler(ImageDim.D3, shadow = false)
        assertTrue(ok(TextureType.TEXTURE_3D, isDepth = false, compares = false, volume))
        assertFalse(ok(TextureType.TEXTURE_2D, isDepth = false, compares = false, volume))
    }
}
