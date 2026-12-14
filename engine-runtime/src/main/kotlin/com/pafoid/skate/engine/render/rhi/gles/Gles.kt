package com.pafoid.skate.engine.render.rhi.gles

object Gles {
    const val NO_ERROR = 0
    const val INVALID_ENUM = 0x0500
    const val INVALID_OPERATION = 0x0502
    const val NONE = 0
    const val FALSE = 0

    const val COLOR_BUFFER_BIT = 0x4000
    const val DEPTH_BUFFER_BIT = 0x0100

    const val LINES = 0x0001
    const val TRIANGLES = 0x0004
    const val TRIANGLE_STRIP = 0x0005

    const val NEVER = 0x0200
    const val LESS = 0x0201
    const val EQUAL = 0x0202
    const val LEQUAL = 0x0203
    const val GREATER = 0x0204
    const val NOTEQUAL = 0x0205
    const val GEQUAL = 0x0206
    const val ALWAYS = 0x0207

    const val ZERO = 0
    const val ONE = 1
    const val SRC_ALPHA = 0x0302
    const val ONE_MINUS_SRC_ALPHA = 0x0303
    const val DST_ALPHA = 0x0304
    const val ONE_MINUS_DST_ALPHA = 0x0305

    const val FRONT = 0x0404
    const val BACK = 0x0405

    const val CULL_FACE = 0x0B44
    const val DEPTH_TEST = 0x0B71
    const val BLEND = 0x0BE2
    const val DEBUG_OUTPUT = 0x92E0
    const val SCISSOR_TEST = 0x0C11
    const val POLYGON_OFFSET_FILL = 0x8037
    /** EXT_depth_clamp (same value as desktop GL_DEPTH_CLAMP). */
    const val DEPTH_CLAMP_EXT = 0x864F

    const val UNPACK_ALIGNMENT = 0x0CF5
    const val PACK_ALIGNMENT = 0x0D05
    const val MAX_TEXTURE_SIZE = 0x0D33
    const val MAX_ARRAY_TEXTURE_LAYERS = 0x88FF
    const val MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF
    const val TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE

    const val RENDERER = 0x1F01
    const val VERSION = 0x1F02
    const val EXTENSIONS = 0x1F03
    const val NUM_EXTENSIONS = 0x821D
    const val NUM_COMPRESSED_TEXTURE_FORMATS = 0x86A2
    const val COMPRESSED_TEXTURE_FORMATS = 0x86A3

    const val UNSIGNED_BYTE = 0x1401
    const val INT = 0x1404
    const val UNSIGNED_INT = 0x1405
    const val FLOAT = 0x1406
    const val HALF_FLOAT = 0x140B
    /** OES_texture_half_float's enum, which EXT_color_buffer_half_float names for ReadPixels. */
    const val HALF_FLOAT_OES = 0x8D61
    const val UNSIGNED_INT_10F_11F_11F_REV = 0x8C3B
    const val IMPLEMENTATION_COLOR_READ_TYPE = 0x8B9A
    const val IMPLEMENTATION_COLOR_READ_FORMAT = 0x8B9B

    const val DEPTH_COMPONENT = 0x1902
    const val RED = 0x1903
    const val RGB = 0x1907
    const val RGBA = 0x1908
    const val R8 = 0x8229
    const val RGB8 = 0x8051
    const val RGBA8 = 0x8058
    const val SRGB8_ALPHA8 = 0x8C43
    const val COMPRESSED_RGB8_ETC2 = 0x9274
    const val COMPRESSED_SRGB8_ETC2 = 0x9275
    const val COMPRESSED_RGBA8_ETC2_EAC = 0x9278
    const val COMPRESSED_SRGB8_ALPHA8_ETC2_EAC = 0x9279
    const val COMPRESSED_RGBA_ASTC_4x4 = 0x93B0
    const val COMPRESSED_SRGB8_ALPHA8_ASTC_4x4 = 0x93D0
    const val RGB32F = 0x8815
    const val RGBA32F = 0x8814
    const val RGBA16F = 0x881A
    const val R11F_G11F_B10F = 0x8C3A
    const val DEPTH_COMPONENT32F = 0x8CAC

    const val NEAREST = 0x2600
    const val LINEAR = 0x2601
    const val NEAREST_MIPMAP_NEAREST = 0x2700
    const val NEAREST_MIPMAP_LINEAR = 0x2702
    const val LINEAR_MIPMAP_LINEAR = 0x2703
    const val TEXTURE_MAG_FILTER = 0x2800
    const val TEXTURE_MIN_FILTER = 0x2801
    const val TEXTURE_WRAP_S = 0x2802
    const val TEXTURE_WRAP_T = 0x2803
    const val TEXTURE_WRAP_R = 0x8072
    const val REPEAT = 0x2901
    const val CLAMP_TO_EDGE = 0x812F
    const val TEXTURE_MAX_LEVEL = 0x813D
    const val TEXTURE_COMPARE_MODE = 0x884C
    const val TEXTURE_COMPARE_FUNC = 0x884D
    const val COMPARE_REF_TO_TEXTURE = 0x884E

    const val TEXTURE_2D = 0x0DE1
    const val TEXTURE_2D_ARRAY = 0x8C1A
    const val TEXTURE_CUBE_MAP = 0x8513
    const val TEXTURE_CUBE_MAP_POSITIVE_X = 0x8515
    const val TEXTURE0 = 0x84C0

    const val ARRAY_BUFFER = 0x8892
    const val ELEMENT_ARRAY_BUFFER = 0x8893
    const val COPY_WRITE_BUFFER = 0x8F37
    const val UNIFORM_BUFFER = 0x8A11
    const val STREAM_DRAW = 0x88E0
    const val STATIC_DRAW = 0x88E4
    const val DYNAMIC_DRAW = 0x88E8

    const val FRAMEBUFFER = 0x8D40
    const val READ_FRAMEBUFFER = 0x8CA8
    const val DRAW_FRAMEBUFFER = 0x8CA9
    const val FRAMEBUFFER_COMPLETE = 0x8CD5
    const val COLOR_ATTACHMENT0 = 0x8CE0
    const val DEPTH_ATTACHMENT = 0x8D00

    const val FRAGMENT_SHADER = 0x8B30
    const val VERTEX_SHADER = 0x8B31
    const val COMPILE_STATUS = 0x8B81
    const val LINK_STATUS = 0x8B82
    const val INVALID_INDEX = -1

    const val QUERY_RESULT = 0x8866
    const val QUERY_RESULT_AVAILABLE = 0x8867
    /** EXT_disjoint_timer_query. */
    const val TIME_ELAPSED_EXT = 0x88BF
    const val GPU_DISJOINT_EXT = 0x8FBB
}
