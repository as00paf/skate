package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.glcommon.Gl

/** GL ES-only enum values. The ones desktop GL shares (same numbers) are in [Gl]. */
object Gles {
    /** Core in GL ES 3.2, KHR_debug before. */
    const val DEBUG_OUTPUT = 0x92E0

    /** OES_texture_half_float's enum, which EXT_color_buffer_half_float names for ReadPixels. */
    const val HALF_FLOAT_OES = 0x8D61
    const val IMPLEMENTATION_COLOR_READ_TYPE = 0x8B9A
    const val IMPLEMENTATION_COLOR_READ_FORMAT = 0x8B9B

    const val COMPRESSED_RGB8_ETC2 = 0x9274
    const val COMPRESSED_SRGB8_ETC2 = 0x9275
    const val COMPRESSED_RGBA8_ETC2_EAC = 0x9278
    const val COMPRESSED_SRGB8_ALPHA8_ETC2_EAC = 0x9279
    const val COMPRESSED_RGBA_ASTC_4x4 = 0x93B0
    const val COMPRESSED_SRGB8_ALPHA8_ASTC_4x4 = 0x93D0
}
