package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Topology
import com.pafoid.skate.engine.render.rhi.Wrap

data class GlesTexFormat(val internal: Int, val format: Int, val type: Int)

object GlesFormats {
    fun usage(update: BufferUpdate): Int = when (update) {
        BufferUpdate.STATIC -> Gles.STATIC_DRAW
        BufferUpdate.DYNAMIC -> Gles.DYNAMIC_DRAW
        BufferUpdate.STREAM -> Gles.STREAM_DRAW
    }

    /** Upload target: never GL_ELEMENT_ARRAY_BUFFER, which is state of the bound VAO. */
    fun uploadTarget(usage: BufferUsage): Int = when (usage) {
        BufferUsage.VERTEX, BufferUsage.INSTANCE -> Gles.ARRAY_BUFFER
        BufferUsage.INDEX -> Gles.COPY_WRITE_BUFFER
        BufferUsage.UNIFORM -> Gles.UNIFORM_BUFFER
    }

    fun textureTarget(type: TextureType): Int = when (type) {
        TextureType.TEXTURE_2D -> Gles.TEXTURE_2D
        TextureType.TEXTURE_2D_ARRAY -> Gles.TEXTURE_2D_ARRAY
        TextureType.CUBE -> Gles.TEXTURE_CUBE_MAP
    }

    /**
     * GL ES has no generic compressed formats, so COMPRESSED textures are stored uncompressed (ASTC comes from export
     * cooking). Float attachments take what [features] can render to: RGB32F becomes RGBA32F (GL ES renders to no
     * three-channel float format), else RGBA16F, else RGBA8, which cannot hold picking ids; RGBA16F falls back to
     * R11F_G11F_B10F (no alpha), else RGBA8 (values clamp to 0..1, which the engine's LDR scene target already is).
     */
    fun texture(format: PixelFormat, attachment: Boolean = false, features: GlesFeatures = GlesFeatures.NONE): GlesTexFormat =
        if (attachment) attachment(format, features) else texture(format)

    private fun attachment(format: PixelFormat, features: GlesFeatures): GlesTexFormat = when (format) {
        PixelFormat.RGB32F -> when {
            features.colorBufferFloat -> GlesTexFormat(Gles.RGBA32F, Gles.RGBA, Gles.FLOAT)
            features.colorBufferHalfFloat -> GlesTexFormat(Gles.RGBA16F, Gles.RGBA, Gles.FLOAT)
            else -> GlesTexFormat(Gles.RGBA8, Gles.RGBA, Gles.UNSIGNED_BYTE)
        }
        PixelFormat.RGBA16F -> when {
            features.colorBufferHalfFloat -> GlesTexFormat(Gles.RGBA16F, Gles.RGBA, Gles.FLOAT)
            features.packedFloatTarget -> GlesTexFormat(Gles.R11F_G11F_B10F, Gles.RGB, Gles.FLOAT)
            else -> GlesTexFormat(Gles.RGBA8, Gles.RGBA, Gles.UNSIGNED_BYTE)
        }
        else -> texture(format)
    }

    /**
     * What a float attachment loses when stored as [stored] (from [attachment]'s fallbacks), or null when nothing is
     * lost. The picking target keeps entity ids in RGB32F: RGBA16F holds integers exactly only up to 2048, RGBA8 clamps
     * every id to 1.
     */
    fun fallbackLoss(format: PixelFormat, stored: Int): String? = when {
        format != PixelFormat.RGB32F && format != PixelFormat.RGBA16F -> null
        stored == Gles.RGBA8 -> "stored as RGBA8, values clamp to 0..1"
        format == PixelFormat.RGB32F && stored == Gles.RGBA16F -> "stored as RGBA16F, integers stay exact only up to 2048"
        format == PixelFormat.RGBA16F && stored == Gles.R11F_G11F_B10F -> "stored as R11F_G11F_B10F, alpha is dropped and values are unsigned"
        else -> null
    }

    private fun texture(format: PixelFormat): GlesTexFormat = when (format) {
        PixelFormat.R8 -> GlesTexFormat(Gles.R8, Gles.RED, Gles.UNSIGNED_BYTE)
        PixelFormat.RGB8 -> GlesTexFormat(Gles.RGB8, Gles.RGB, Gles.UNSIGNED_BYTE)
        PixelFormat.RGBA8, PixelFormat.COMPRESSED_RGBA -> GlesTexFormat(Gles.RGBA8, Gles.RGBA, Gles.UNSIGNED_BYTE)
        PixelFormat.SRGBA8, PixelFormat.COMPRESSED_SRGBA -> GlesTexFormat(Gles.SRGB8_ALPHA8, Gles.RGBA, Gles.UNSIGNED_BYTE)
        PixelFormat.RGB32F -> GlesTexFormat(Gles.RGB32F, Gles.RGB, Gles.FLOAT)
        PixelFormat.RGBA16F -> GlesTexFormat(Gles.RGBA16F, Gles.RGBA, Gles.FLOAT)
        PixelFormat.DEPTH32F -> GlesTexFormat(Gles.DEPTH_COMPONENT32F, Gles.DEPTH_COMPONENT, Gles.FLOAT)
    }

    /** The compressed internal format of cooked [blocks]; [srgb] decodes to linear on sampling. */
    fun blocks(blocks: BlockFormat, srgb: Boolean): Int = when (blocks) {
        BlockFormat.ASTC_4X4 -> if (srgb) Gles.COMPRESSED_SRGB8_ALPHA8_ASTC_4x4 else Gles.COMPRESSED_RGBA_ASTC_4x4
        BlockFormat.ETC2_RGB8 -> if (srgb) Gles.COMPRESSED_SRGB8_ETC2 else Gles.COMPRESSED_RGB8_ETC2
        BlockFormat.ETC2_RGBA8 -> if (srgb) Gles.COMPRESSED_SRGB8_ALPHA8_ETC2_EAC else Gles.COMPRESSED_RGBA8_ETC2_EAC
    }

    /** ETC2 is core since GL ES 3.0; ASTC needs [GlesFeatures.astc]. */
    fun blockFormats(features: GlesFeatures): Set<BlockFormat> =
        if (features.astc) BlockFormat.entries.toSet() else setOf(BlockFormat.ETC2_RGB8, BlockFormat.ETC2_RGBA8)

    /**
     * The filter GL ES can apply to [format]: a depth texture read without compare, or a 32-bit float texture without
     * OES_texture_float_linear, is incomplete (samples zero) under any filtering, so it samples NEAREST instead.
     */
    fun filter(filter: Filter, format: PixelFormat, compare: Boolean, floatLinear: Boolean): Int {
        val nearestOnly = (format.isDepth && !compare) || (format == PixelFormat.RGB32F && !floatLinear)
        return when (filter) {
            Filter.NEAREST -> Gles.NEAREST
            Filter.LINEAR -> if (nearestOnly) Gles.NEAREST else Gles.LINEAR
            Filter.NEAREST_MIPMAP_LINEAR -> if (nearestOnly) Gles.NEAREST_MIPMAP_NEAREST else Gles.NEAREST_MIPMAP_LINEAR
            Filter.LINEAR_MIPMAP_LINEAR -> if (nearestOnly) Gles.NEAREST_MIPMAP_NEAREST else Gles.LINEAR_MIPMAP_LINEAR
        }
    }

    fun wrap(wrap: Wrap): Int = when (wrap) {
        Wrap.REPEAT -> Gles.REPEAT
        Wrap.CLAMP_TO_EDGE -> Gles.CLAMP_TO_EDGE
    }

    fun compare(func: CompareFunc): Int = when (func) {
        CompareFunc.NEVER -> Gles.NEVER
        CompareFunc.LESS -> Gles.LESS
        CompareFunc.EQUAL -> Gles.EQUAL
        CompareFunc.LESS_EQUAL -> Gles.LEQUAL
        CompareFunc.GREATER -> Gles.GREATER
        CompareFunc.NOT_EQUAL -> Gles.NOTEQUAL
        CompareFunc.GREATER_EQUAL -> Gles.GEQUAL
        CompareFunc.ALWAYS -> Gles.ALWAYS
    }

    fun blend(factor: BlendFactor): Int = when (factor) {
        BlendFactor.ZERO -> Gles.ZERO
        BlendFactor.ONE -> Gles.ONE
        BlendFactor.SRC_ALPHA -> Gles.SRC_ALPHA
        BlendFactor.ONE_MINUS_SRC_ALPHA -> Gles.ONE_MINUS_SRC_ALPHA
        BlendFactor.DST_ALPHA -> Gles.DST_ALPHA
        BlendFactor.ONE_MINUS_DST_ALPHA -> Gles.ONE_MINUS_DST_ALPHA
    }

    fun topology(topology: Topology): Int = when (topology) {
        Topology.TRIANGLES -> Gles.TRIANGLES
        Topology.TRIANGLE_STRIP -> Gles.TRIANGLE_STRIP
        Topology.LINES -> Gles.LINES
    }
}
