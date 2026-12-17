package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.glcommon.Gl

data class GlesTexFormat(val internal: Int, val format: Int, val type: Int)

object GlesFormats {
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
            features.colorBufferFloat -> GlesTexFormat(Gl.RGBA32F, Gl.RGBA, Gl.FLOAT)
            features.colorBufferHalfFloat -> GlesTexFormat(Gl.RGBA16F, Gl.RGBA, Gl.FLOAT)
            else -> GlesTexFormat(Gl.RGBA8, Gl.RGBA, Gl.UNSIGNED_BYTE)
        }
        PixelFormat.RGBA16F -> when {
            features.colorBufferHalfFloat -> GlesTexFormat(Gl.RGBA16F, Gl.RGBA, Gl.FLOAT)
            features.packedFloatTarget -> GlesTexFormat(Gl.R11F_G11F_B10F, Gl.RGB, Gl.FLOAT)
            else -> GlesTexFormat(Gl.RGBA8, Gl.RGBA, Gl.UNSIGNED_BYTE)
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
        stored == Gl.RGBA8 -> "stored as RGBA8, values clamp to 0..1"
        format == PixelFormat.RGB32F && stored == Gl.RGBA16F -> "stored as RGBA16F, integers stay exact only up to 2048"
        format == PixelFormat.RGBA16F && stored == Gl.R11F_G11F_B10F ->
            "stored as R11F_G11F_B10F, alpha is dropped and values are unsigned"
        else -> null
    }

    private fun texture(format: PixelFormat): GlesTexFormat = when (format) {
        PixelFormat.R8 -> GlesTexFormat(Gl.R8, Gl.RED, Gl.UNSIGNED_BYTE)
        PixelFormat.RGB8 -> GlesTexFormat(Gl.RGB8, Gl.RGB, Gl.UNSIGNED_BYTE)
        PixelFormat.RGBA8, PixelFormat.COMPRESSED_RGBA -> GlesTexFormat(Gl.RGBA8, Gl.RGBA, Gl.UNSIGNED_BYTE)
        PixelFormat.SRGBA8, PixelFormat.COMPRESSED_SRGBA -> GlesTexFormat(Gl.SRGB8_ALPHA8, Gl.RGBA, Gl.UNSIGNED_BYTE)
        PixelFormat.RGB32F -> GlesTexFormat(Gl.RGB32F, Gl.RGB, Gl.FLOAT)
        PixelFormat.RGBA16F -> GlesTexFormat(Gl.RGBA16F, Gl.RGBA, Gl.FLOAT)
        PixelFormat.DEPTH32F -> GlesTexFormat(Gl.DEPTH_COMPONENT32F, Gl.DEPTH_COMPONENT, Gl.FLOAT)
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
            Filter.NEAREST -> Gl.NEAREST
            Filter.LINEAR -> if (nearestOnly) Gl.NEAREST else Gl.LINEAR
            Filter.NEAREST_MIPMAP_LINEAR -> if (nearestOnly) Gl.NEAREST_MIPMAP_NEAREST else Gl.NEAREST_MIPMAP_LINEAR
            Filter.LINEAR_MIPMAP_LINEAR -> if (nearestOnly) Gl.NEAREST_MIPMAP_NEAREST else Gl.LINEAR_MIPMAP_LINEAR
        }
    }
}
