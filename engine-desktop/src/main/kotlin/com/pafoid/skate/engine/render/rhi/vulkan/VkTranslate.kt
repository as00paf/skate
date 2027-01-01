package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.CullMode
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.Topology
import com.pafoid.skate.engine.render.rhi.Wrap
import org.joml.Vector2f
import org.joml.Vector2fc
import org.lwjgl.vulkan.VK10.VK_BLEND_FACTOR_DST_ALPHA
import org.lwjgl.vulkan.VK10.VK_BLEND_FACTOR_ONE
import org.lwjgl.vulkan.VK10.VK_BLEND_FACTOR_ONE_MINUS_DST_ALPHA
import org.lwjgl.vulkan.VK10.VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA
import org.lwjgl.vulkan.VK10.VK_BLEND_FACTOR_SRC_ALPHA
import org.lwjgl.vulkan.VK10.VK_BLEND_FACTOR_ZERO
import org.lwjgl.vulkan.VK10.VK_COMPARE_OP_ALWAYS
import org.lwjgl.vulkan.VK10.VK_COMPARE_OP_EQUAL
import org.lwjgl.vulkan.VK10.VK_COMPARE_OP_GREATER
import org.lwjgl.vulkan.VK10.VK_COMPARE_OP_GREATER_OR_EQUAL
import org.lwjgl.vulkan.VK10.VK_COMPARE_OP_LESS
import org.lwjgl.vulkan.VK10.VK_COMPARE_OP_LESS_OR_EQUAL
import org.lwjgl.vulkan.VK10.VK_COMPARE_OP_NEVER
import org.lwjgl.vulkan.VK10.VK_COMPARE_OP_NOT_EQUAL
import org.lwjgl.vulkan.VK10.VK_CULL_MODE_BACK_BIT
import org.lwjgl.vulkan.VK10.VK_CULL_MODE_FRONT_BIT
import org.lwjgl.vulkan.VK10.VK_CULL_MODE_NONE
import org.lwjgl.vulkan.VK10.VK_FILTER_LINEAR
import org.lwjgl.vulkan.VK10.VK_FILTER_NEAREST
import org.lwjgl.vulkan.VK10.VK_FORMAT_BC3_SRGB_BLOCK
import org.lwjgl.vulkan.VK10.VK_FORMAT_BC3_UNORM_BLOCK
import org.lwjgl.vulkan.VK10.VK_FORMAT_D32_SFLOAT
import org.lwjgl.vulkan.VK10.VK_FORMAT_R16G16B16A16_SFLOAT
import org.lwjgl.vulkan.VK10.VK_FORMAT_R32G32B32A32_SFLOAT
import org.lwjgl.vulkan.VK10.VK_FORMAT_R32G32B32A32_SINT
import org.lwjgl.vulkan.VK10.VK_FORMAT_R32G32B32_SFLOAT
import org.lwjgl.vulkan.VK10.VK_FORMAT_R32G32_SFLOAT
import org.lwjgl.vulkan.VK10.VK_FORMAT_R32_SFLOAT
import org.lwjgl.vulkan.VK10.VK_FORMAT_R32_SINT
import org.lwjgl.vulkan.VK10.VK_FORMAT_R8G8B8A8_SRGB
import org.lwjgl.vulkan.VK10.VK_FORMAT_R8G8B8A8_UNORM
import org.lwjgl.vulkan.VK10.VK_FORMAT_R8_UNORM
import org.lwjgl.vulkan.VK10.VK_PRIMITIVE_TOPOLOGY_LINE_LIST
import org.lwjgl.vulkan.VK10.VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST
import org.lwjgl.vulkan.VK10.VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP
import org.lwjgl.vulkan.VK10.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE
import org.lwjgl.vulkan.VK10.VK_SAMPLER_ADDRESS_MODE_REPEAT
import org.lwjgl.vulkan.VK10.VK_SAMPLER_MIPMAP_MODE_LINEAR
import org.lwjgl.vulkan.VK10.VK_SAMPLER_MIPMAP_MODE_NEAREST
import org.lwjgl.vulkan.VK10.VK_SAMPLE_COUNT_1_BIT
import org.lwjgl.vulkan.VK10.VK_SAMPLE_COUNT_2_BIT
import org.lwjgl.vulkan.VK10.VK_SAMPLE_COUNT_4_BIT
import org.lwjgl.vulkan.VK10.VK_SAMPLE_COUNT_8_BIT

object VkTranslate {
    fun compareOp(func: CompareFunc): Int = when (func) {
        CompareFunc.NEVER -> VK_COMPARE_OP_NEVER
        CompareFunc.LESS -> VK_COMPARE_OP_LESS
        CompareFunc.EQUAL -> VK_COMPARE_OP_EQUAL
        CompareFunc.LESS_EQUAL -> VK_COMPARE_OP_LESS_OR_EQUAL
        CompareFunc.GREATER -> VK_COMPARE_OP_GREATER
        CompareFunc.NOT_EQUAL -> VK_COMPARE_OP_NOT_EQUAL
        CompareFunc.GREATER_EQUAL -> VK_COMPARE_OP_GREATER_OR_EQUAL
        CompareFunc.ALWAYS -> VK_COMPARE_OP_ALWAYS
    }

    fun blendFactor(factor: BlendFactor): Int = when (factor) {
        BlendFactor.ZERO -> VK_BLEND_FACTOR_ZERO
        BlendFactor.ONE -> VK_BLEND_FACTOR_ONE
        BlendFactor.SRC_ALPHA -> VK_BLEND_FACTOR_SRC_ALPHA
        BlendFactor.ONE_MINUS_SRC_ALPHA -> VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA
        BlendFactor.DST_ALPHA -> VK_BLEND_FACTOR_DST_ALPHA
        BlendFactor.ONE_MINUS_DST_ALPHA -> VK_BLEND_FACTOR_ONE_MINUS_DST_ALPHA
    }

    fun cullMode(cull: CullMode): Int = when (cull) {
        CullMode.NONE -> VK_CULL_MODE_NONE
        CullMode.BACK -> VK_CULL_MODE_BACK_BIT
        CullMode.FRONT -> VK_CULL_MODE_FRONT_BIT
    }

    fun topology(topology: Topology): Int = when (topology) {
        Topology.TRIANGLES -> VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST
        Topology.TRIANGLE_STRIP -> VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP
        Topology.LINES -> VK_PRIMITIVE_TOPOLOGY_LINE_LIST
    }

    fun attributeFormat(type: AttributeType): Int = when (type) {
        AttributeType.FLOAT -> VK_FORMAT_R32_SFLOAT
        AttributeType.VEC2 -> VK_FORMAT_R32G32_SFLOAT
        AttributeType.VEC3 -> VK_FORMAT_R32G32B32_SFLOAT
        AttributeType.VEC4 -> VK_FORMAT_R32G32B32A32_SFLOAT
        AttributeType.INT -> VK_FORMAT_R32_SINT
        AttributeType.IVEC4 -> VK_FORMAT_R32G32B32A32_SINT
    }

    /** Three-channel formats are widened to four: optimal-tiling RGB8 and RGB32F are rarely sampleable or renderable. */
    fun imageFormat(format: PixelFormat, blockCompression: Boolean = false): Int = when {
        blockCompression && format == PixelFormat.COMPRESSED_RGBA -> VK_FORMAT_BC3_UNORM_BLOCK
        blockCompression && format == PixelFormat.COMPRESSED_SRGBA -> VK_FORMAT_BC3_SRGB_BLOCK
        else -> plainFormat(format)
    }

    private fun plainFormat(format: PixelFormat): Int = when (format) {
        PixelFormat.R8 -> VK_FORMAT_R8_UNORM
        PixelFormat.RGB8, PixelFormat.RGBA8, PixelFormat.COMPRESSED_RGBA -> VK_FORMAT_R8G8B8A8_UNORM
        PixelFormat.SRGBA8, PixelFormat.COMPRESSED_SRGBA -> VK_FORMAT_R8G8B8A8_SRGB
        PixelFormat.RGB32F -> VK_FORMAT_R32G32B32A32_SFLOAT
        PixelFormat.RGBA16F -> VK_FORMAT_R16G16B16A16_SFLOAT
        PixelFormat.DEPTH32F -> VK_FORMAT_D32_SFLOAT
    }

    /** The smallest count in [supported] (a mask of `VK_SAMPLE_COUNT_n_BIT`) with at least [wanted] samples. */
    fun sampleCount(wanted: Int, supported: Int): Int {
        var count = maxOf(1, Integer.highestOneBit(supported))
        var smaller = count shr 1
        while (smaller >= maxOf(1, wanted)) {
            if (supported and smaller != 0) count = smaller
            smaller = smaller shr 1
        }
        return count
    }

    /** Sample 0 of Vulkan's standard sample locations, from the pixel's centre. */
    fun firstSample(samples: Int): Vector2fc = when (samples) {
        VK_SAMPLE_COUNT_1_BIT -> Vector2f()
        VK_SAMPLE_COUNT_2_BIT -> Vector2f(0.25f, 0.25f)
        VK_SAMPLE_COUNT_4_BIT -> Vector2f(-0.125f, -0.375f)
        VK_SAMPLE_COUNT_8_BIT -> Vector2f(0.0625f, -0.1875f)
        else -> Vector2f(0.0625f, 0.0625f)
    }

    fun imageTexelSize(format: PixelFormat): Int = when (format) {
        PixelFormat.RGB8 -> 4
        PixelFormat.RGB32F -> 16
        else -> format.bytesPerPixel
    }

    fun widenToFour(src: ByteArray, channelBytes: Int, alpha: ByteArray): ByteArray {
        val texels = src.size / (3 * channelBytes)
        val dst = ByteArray(texels * 4 * channelBytes)
        for (t in 0 until texels) {
            System.arraycopy(src, t * 3 * channelBytes, dst, t * 4 * channelBytes, 3 * channelBytes)
            System.arraycopy(alpha, 0, dst, t * 4 * channelBytes + 3 * channelBytes, channelBytes)
        }
        return dst
    }

    fun filter(filter: Filter): Int = when (filter) {
        Filter.NEAREST, Filter.NEAREST_MIPMAP_LINEAR -> VK_FILTER_NEAREST
        Filter.LINEAR, Filter.LINEAR_MIPMAP_LINEAR -> VK_FILTER_LINEAR
    }

    /** Non-mipmapped filters clamp to level 0 through the sampler's max LOD. */
    fun mipmapMode(filter: Filter): Int = when (filter) {
        Filter.NEAREST_MIPMAP_LINEAR, Filter.LINEAR_MIPMAP_LINEAR -> VK_SAMPLER_MIPMAP_MODE_LINEAR
        else -> VK_SAMPLER_MIPMAP_MODE_NEAREST
    }

    fun usesMips(filter: Filter) = filter == Filter.NEAREST_MIPMAP_LINEAR || filter == Filter.LINEAR_MIPMAP_LINEAR

    fun addressMode(wrap: Wrap): Int = when (wrap) {
        Wrap.REPEAT -> VK_SAMPLER_ADDRESS_MODE_REPEAT
        Wrap.CLAMP_TO_EDGE -> VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE
    }
}
