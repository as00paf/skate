package com.pafoid.skate.engine.render.rhi

/** Descriptors are immutable, built once per pass, material or asset, never per draw. */

/** Origin is the target's bottom-left on GL; the backend owns any flip. */
data class IntRect(val x: Int, val y: Int, val width: Int, val height: Int) {
    init {
        require(width >= 0 && height >= 0) { "IntRect needs a non-negative size, got ${width}x$height" }
    }

    val isEmpty: Boolean get() = width == 0 || height == 0
}

/** A null field keeps that attachment's contents. */
data class ClearValues(
    val color: FloatArray? = null,
    val depth: Float? = null,
) {
    init {
        require(color == null || color.size == 4) { "Clear color needs RGBA" }
        require(depth == null || depth in 0f..1f) { "Clear depth is in [0, 1], got $depth" }
    }

    override fun equals(other: Any?): Boolean =
        other is ClearValues && depth == other.depth && (color?.contentEquals(other.color) ?: (other.color == null))

    override fun hashCode(): Int = 31 * (color?.contentHashCode() ?: 0) + (depth?.hashCode() ?: 0)

    companion object {
        val COLOR_AND_DEPTH = ClearValues(floatArrayOf(0f, 0f, 0f, 1f), 1f)
        val DEPTH = ClearValues(depth = 1f)
    }
}

enum class Topology { TRIANGLES, TRIANGLE_STRIP, LINES }

enum class CompareFunc { NEVER, LESS, EQUAL, LESS_EQUAL, GREATER, NOT_EQUAL, GREATER_EQUAL, ALWAYS }

/** [clamp] keeps shadow casters behind the near plane. */
data class DepthState(
    val test: Boolean = true,
    val write: Boolean = true,
    val func: CompareFunc = CompareFunc.LESS,
    val clamp: Boolean = false,
) {
    companion object {
        val READ_WRITE_LESS = DepthState()
        val READ_ONLY_LESS_EQUAL = DepthState(write = false, func = CompareFunc.LESS_EQUAL)
        val DISABLED = DepthState(test = false, write = false)
    }
}

enum class BlendFactor { ZERO, ONE, SRC_ALPHA, ONE_MINUS_SRC_ALPHA, DST_ALPHA, ONE_MINUS_DST_ALPHA }

/** [enabled] false ignores the factors. */
data class BlendState(
    val enabled: Boolean,
    val srcRgb: BlendFactor = BlendFactor.ONE,
    val dstRgb: BlendFactor = BlendFactor.ZERO,
    val srcAlpha: BlendFactor = BlendFactor.ONE,
    val dstAlpha: BlendFactor = BlendFactor.ZERO,
) {
    companion object {
        val OPAQUE = BlendState(enabled = false)

        val ALPHA = BlendState(
            true, BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA,
        )

        /** Target alpha only accumulates, so the target stays opaque. */
        val ALPHA_KEEP_TARGET_OPAQUE = BlendState(
            true, BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA,
        )
        /** Target alpha stays opaque. */
        val ADDITIVE = BlendState(true, BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA)
    }
}

enum class CullMode { NONE, BACK, FRONT }

data class PolygonOffset(val factor: Float, val units: Float)

enum class BufferUsage { VERTEX, INDEX, UNIFORM, INSTANCE }

/** STATIC (once), DYNAMIC (every few frames), STREAM (every frame, rewritten whole). */
enum class BufferUpdate { STATIC, DYNAMIC, STREAM }

data class BufferDesc(val usage: BufferUsage, val size: Long, val update: BufferUpdate = BufferUpdate.STATIC) {
    init {
        require(size > 0) { "Buffer size must be positive, got $size" }
    }
}

/** [TEXTURE_3D] needs [RhiCaps.texture3D]. */
enum class TextureType { TEXTURE_2D, TEXTURE_2D_ARRAY, CUBE, TEXTURE_3D }

/**
 * [bytesPerPixel] is the size of the uncompressed texels uploaded. SRGBA8 formats are decoded to linear by the
 * hardware. COMPRESSED formats take encoded blocks through [RhiTexture.uploadBlocks] on a device with
 * [RhiCaps.blockCompression], and RGBA8 data, stored uncompressed, on any other.
 */
enum class PixelFormat(val bytesPerPixel: Int, val isDepth: Boolean = false) {
    R8(1), RGB8(3), RGBA8(4), RGB32F(12), RGBA16F(8), DEPTH32F(4, isDepth = true),
    SRGBA8(4), COMPRESSED_RGBA(4), COMPRESSED_SRGBA(4);

    val isSrgb: Boolean get() = this == SRGBA8 || this == COMPRESSED_SRGBA
    val isCompressed: Boolean get() = this == COMPRESSED_RGBA || this == COMPRESSED_SRGBA
}

/** GPU block formats a texture is cooked to offline (4x4 texel blocks of [blockBytes] bytes). */
enum class BlockFormat(val blockBytes: Int) {
    ASTC_4X4(16), ETC2_RGB8(8), ETC2_RGBA8(16);

    /** Bytes of one level of [width] x [height] texels. */
    fun size(width: Int, height: Int): Int = ((width + 3) / 4) * ((height + 3) / 4) * blockBytes
}

enum class Filter { NEAREST, LINEAR, NEAREST_MIPMAP_LINEAR, LINEAR_MIPMAP_LINEAR }

enum class Wrap { REPEAT, CLAMP_TO_EDGE }

/**
 * [compare] makes a shadow (depth compare) sampler. [wrap] applies to U (and W), [wrapV] to V (an equirectangular sky
 * repeats around but clamps at the poles).
 */
data class SamplerDesc(
    val minFilter: Filter = Filter.LINEAR,
    val magFilter: Filter = Filter.LINEAR,
    val wrap: Wrap = Wrap.REPEAT,
    val anisotropy: Float = 1f,
    val compare: CompareFunc? = null,
    val wrapV: Wrap = wrap,
)

data class TextureDesc(
    val type: TextureType,
    val format: PixelFormat,
    val width: Int,
    val height: Int,
    val layers: Int = 1,
    val mipLevels: Int = 1,
    val sampler: SamplerDesc = SamplerDesc(),
    /** Filled by [RhiTexture.uploadBlocks] instead of [RhiTexture.upload]; [format] then only says whether it is sRGB. */
    val blocks: BlockFormat? = null,
    /** Slices of a [TextureType.TEXTURE_3D] texture, uploaded whole as layer 0; 1 for every other type. */
    val depth: Int = 1,
) {
    init {
        require(blocks == null || type == TextureType.TEXTURE_2D) { "Block textures are 2D, got $type" }
        require(blocks == null || format == PixelFormat.RGBA8 || format == PixelFormat.SRGBA8) {
            "Block textures say RGBA8 or SRGBA8 (sRGB or not), got $format"
        }
        require(width > 0 && height > 0) { "Texture size must be positive, got ${width}x$height" }
        require(layers >= 1 && mipLevels >= 1) { "Texture needs at least one layer and one mip level" }
        require(type == TextureType.TEXTURE_2D_ARRAY || layers == 1 || (type == TextureType.CUBE && layers == 6)) {
            "Only 2D arrays (or cubes with 6 faces) have several layers"
        }
        require(depth >= 1 && (depth == 1 || type == TextureType.TEXTURE_3D)) {
            "Only 3D textures have a depth, got $depth"
        }
        require(type != TextureType.TEXTURE_3D || layers == 1) { "A 3D texture has one layer, got $layers" }
        require(mipLevels <= fullMipChain(width, height, depth)) {
            "$mipLevels mip levels exceed the ${width}x${height}x$depth chain"
        }
    }

    companion object {
        fun fullMipChain(width: Int, height: Int, depth: Int = 1): Int =
            32 - Integer.numberOfLeadingZeros(maxOf(width, height, depth, 1))
    }
}

/**
 * A [layered] target's attachments are 2D arrays and [RhiCommandList.beginPass] picks the layer (shadow cascades, spot
 * lights, cube faces). Above 1, [msaaSamples] makes a target that is only drawn into: it has no textures, and a blit
 * of equal size into a single-sampled target of the same formats resolves it. Needs [RhiCaps.maxSamples].
 */
data class RenderTargetDesc(
    val width: Int,
    val height: Int,
    val colors: List<PixelFormat> = listOf(PixelFormat.RGBA8),
    val depth: PixelFormat? = PixelFormat.DEPTH32F,
    val layers: Int = 1,
    val layered: Boolean = layers > 1,
    val colorSampler: SamplerDesc = SamplerDesc(),
    val depthSampler: SamplerDesc = SamplerDesc(Filter.NEAREST, Filter.NEAREST),
    val msaaSamples: Int = 0,
) {
    init {
        require(width > 0 && height > 0) { "Render target size must be positive, got ${width}x$height" }
        require(colors.none { it.isDepth }) { "Color attachments can't use a depth format" }
        require(depth == null || depth.isDepth) { "Depth attachment needs a depth format" }
        require(colors.isNotEmpty() || depth != null) { "A render target needs at least one attachment" }
        require(layers >= 1 && (layers == 1 || layered)) { "Only a layered target has several layers, got $layers" }
        require(!multisampled || !layered) { "A multisampled target has one layer" }
    }

    val multisampled: Boolean get() = msaaSamples > 1

    val textureType: TextureType get() = if (layered) TextureType.TEXTURE_2D_ARRAY else TextureType.TEXTURE_2D

    fun colorTexture(index: Int) = TextureDesc(textureType, colors[index], width, height, layers, sampler = colorSampler)

    fun depthTexture(): TextureDesc? = depth?.let { TextureDesc(textureType, it, width, height, layers, sampler = depthSampler) }
}

/** Preprocessed sources: includes and variant defines applied. */
data class ShaderDesc(val name: String, val vertexSource: String, val fragmentSource: String)

enum class ShaderStage { VERTEX, FRAGMENT, LINK }

/** [log] is the driver's message. */
class ShaderCompileError(val stage: ShaderStage, val log: String) : RuntimeException("$stage failed: $log")

enum class AttributeType(val components: Int, val isInteger: Boolean = false) {
    FLOAT(1), VEC2(2), VEC3(3), VEC4(4), INT(1, isInteger = true), IVEC4(4, isInteger = true)
}

/** [location] matches `layout(location = N)` in the shader. */
data class VertexAttribute(val location: Int, val type: AttributeType, val offset: Int)

/** [perInstance] advances once per instance. */
data class VertexBinding(val stride: Int, val attributes: List<VertexAttribute>, val perInstance: Boolean = false)

data class VertexLayoutDesc(val bindings: List<VertexBinding>) {
    init {
        val locations = bindings.flatMap { b -> b.attributes.map { it.location } }
        require(locations.size == locations.toSet().size) { "Duplicate attribute locations: $locations" }
    }
}

/** Without its shader and vertex layout. */
data class PipelineState(
    val topology: Topology = Topology.TRIANGLES,
    val depth: DepthState = DepthState.READ_WRITE_LESS,
    val blend: BlendState = BlendState.OPAQUE,
    val cull: CullMode = CullMode.BACK,
    val polygonOffset: PolygonOffset? = null,
    /** Pixels (Vulkan: the wideLines feature). */
    val lineWidth: Float = 1f,
) {
    fun desc(shader: RhiShader, layout: RhiVertexLayout) = PipelineDesc(shader, layout, this)
}

data class PipelineDesc(
    val shader: RhiShader,
    val layout: RhiVertexLayout,
    val state: PipelineState = PipelineState(),
)

/** Depth needs equal sizes and NEAREST filtering. */
enum class BlitMask(val color: Boolean, val depth: Boolean) {
    COLOR(true, false),
    DEPTH(false, true),
    COLOR_DEPTH(true, true),
}
