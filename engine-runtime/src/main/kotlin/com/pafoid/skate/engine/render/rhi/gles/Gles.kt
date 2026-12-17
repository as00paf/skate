package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.glcommon.Gl

/** GL ES enum values. The ones desktop GL shares come from [Gl]; the literals here are GL ES only. */
object Gles {
    const val NO_ERROR = Gl.NO_ERROR
    const val INVALID_ENUM = Gl.INVALID_ENUM
    const val INVALID_OPERATION = Gl.INVALID_OPERATION
    const val NONE = Gl.NONE
    const val FALSE = Gl.FALSE

    const val COLOR_BUFFER_BIT = Gl.COLOR_BUFFER_BIT
    const val DEPTH_BUFFER_BIT = Gl.DEPTH_BUFFER_BIT

    const val LINES = Gl.LINES
    const val TRIANGLES = Gl.TRIANGLES
    const val TRIANGLE_STRIP = Gl.TRIANGLE_STRIP

    const val NEVER = Gl.NEVER
    const val LESS = Gl.LESS
    const val EQUAL = Gl.EQUAL
    const val LEQUAL = Gl.LEQUAL
    const val GREATER = Gl.GREATER
    const val NOTEQUAL = Gl.NOTEQUAL
    const val GEQUAL = Gl.GEQUAL
    const val ALWAYS = Gl.ALWAYS

    const val ZERO = Gl.ZERO
    const val ONE = Gl.ONE
    const val SRC_ALPHA = Gl.SRC_ALPHA
    const val ONE_MINUS_SRC_ALPHA = Gl.ONE_MINUS_SRC_ALPHA
    const val DST_ALPHA = Gl.DST_ALPHA
    const val ONE_MINUS_DST_ALPHA = Gl.ONE_MINUS_DST_ALPHA

    const val FRONT = Gl.FRONT
    const val BACK = Gl.BACK

    const val CULL_FACE = Gl.CULL_FACE
    const val DEPTH_TEST = Gl.DEPTH_TEST
    const val BLEND = Gl.BLEND
    const val DEBUG_OUTPUT = 0x92E0
    const val SCISSOR_TEST = Gl.SCISSOR_TEST
    const val POLYGON_OFFSET_FILL = Gl.POLYGON_OFFSET_FILL

    /** EXT_depth_clamp. */
    const val DEPTH_CLAMP_EXT = Gl.DEPTH_CLAMP

    const val UNPACK_ALIGNMENT = Gl.UNPACK_ALIGNMENT
    const val PACK_ALIGNMENT = Gl.PACK_ALIGNMENT
    const val MAX_TEXTURE_SIZE = Gl.MAX_TEXTURE_SIZE
    const val MAX_ARRAY_TEXTURE_LAYERS = Gl.MAX_ARRAY_TEXTURE_LAYERS
    const val MAX_TEXTURE_MAX_ANISOTROPY_EXT = Gl.MAX_TEXTURE_MAX_ANISOTROPY
    const val TEXTURE_MAX_ANISOTROPY_EXT = Gl.TEXTURE_MAX_ANISOTROPY

    const val RENDERER = Gl.RENDERER
    const val VERSION = Gl.VERSION
    const val EXTENSIONS = Gl.EXTENSIONS
    const val NUM_EXTENSIONS = Gl.NUM_EXTENSIONS
    const val NUM_COMPRESSED_TEXTURE_FORMATS = Gl.NUM_COMPRESSED_TEXTURE_FORMATS
    const val COMPRESSED_TEXTURE_FORMATS = Gl.COMPRESSED_TEXTURE_FORMATS

    const val UNSIGNED_BYTE = Gl.UNSIGNED_BYTE
    const val INT = Gl.INT
    const val UNSIGNED_INT = Gl.UNSIGNED_INT
    const val FLOAT = Gl.FLOAT
    const val HALF_FLOAT = Gl.HALF_FLOAT
    /** OES_texture_half_float's enum, which EXT_color_buffer_half_float names for ReadPixels. */
    const val HALF_FLOAT_OES = 0x8D61
    const val UNSIGNED_INT_10F_11F_11F_REV = Gl.UNSIGNED_INT_10F_11F_11F_REV
    const val IMPLEMENTATION_COLOR_READ_TYPE = 0x8B9A
    const val IMPLEMENTATION_COLOR_READ_FORMAT = 0x8B9B

    const val DEPTH_COMPONENT = Gl.DEPTH_COMPONENT
    const val RED = Gl.RED
    const val RGB = Gl.RGB
    const val RGBA = Gl.RGBA
    const val R8 = Gl.R8
    const val RGB8 = Gl.RGB8
    const val RGBA8 = Gl.RGBA8
    const val SRGB8_ALPHA8 = Gl.SRGB8_ALPHA8
    const val COMPRESSED_RGB8_ETC2 = 0x9274
    const val COMPRESSED_SRGB8_ETC2 = 0x9275
    const val COMPRESSED_RGBA8_ETC2_EAC = 0x9278
    const val COMPRESSED_SRGB8_ALPHA8_ETC2_EAC = 0x9279
    const val COMPRESSED_RGBA_ASTC_4x4 = 0x93B0
    const val COMPRESSED_SRGB8_ALPHA8_ASTC_4x4 = 0x93D0
    const val RGB32F = Gl.RGB32F
    const val RGBA32F = Gl.RGBA32F
    const val RGBA16F = Gl.RGBA16F
    const val R11F_G11F_B10F = Gl.R11F_G11F_B10F
    const val DEPTH_COMPONENT32F = Gl.DEPTH_COMPONENT32F

    const val NEAREST = Gl.NEAREST
    const val LINEAR = Gl.LINEAR
    const val NEAREST_MIPMAP_NEAREST = Gl.NEAREST_MIPMAP_NEAREST
    const val NEAREST_MIPMAP_LINEAR = Gl.NEAREST_MIPMAP_LINEAR
    const val LINEAR_MIPMAP_LINEAR = Gl.LINEAR_MIPMAP_LINEAR
    const val TEXTURE_MAG_FILTER = Gl.TEXTURE_MAG_FILTER
    const val TEXTURE_MIN_FILTER = Gl.TEXTURE_MIN_FILTER
    const val TEXTURE_WRAP_S = Gl.TEXTURE_WRAP_S
    const val TEXTURE_WRAP_T = Gl.TEXTURE_WRAP_T
    const val TEXTURE_WRAP_R = Gl.TEXTURE_WRAP_R
    const val REPEAT = Gl.REPEAT
    const val CLAMP_TO_EDGE = Gl.CLAMP_TO_EDGE
    const val TEXTURE_MAX_LEVEL = Gl.TEXTURE_MAX_LEVEL
    const val TEXTURE_COMPARE_MODE = Gl.TEXTURE_COMPARE_MODE
    const val TEXTURE_COMPARE_FUNC = Gl.TEXTURE_COMPARE_FUNC
    const val COMPARE_REF_TO_TEXTURE = Gl.COMPARE_REF_TO_TEXTURE

    const val TEXTURE_2D = Gl.TEXTURE_2D
    const val TEXTURE_2D_ARRAY = Gl.TEXTURE_2D_ARRAY
    const val TEXTURE_CUBE_MAP = Gl.TEXTURE_CUBE_MAP
    const val TEXTURE_CUBE_MAP_POSITIVE_X = Gl.TEXTURE_CUBE_MAP_POSITIVE_X
    const val TEXTURE0 = Gl.TEXTURE0

    const val ARRAY_BUFFER = Gl.ARRAY_BUFFER
    const val ELEMENT_ARRAY_BUFFER = Gl.ELEMENT_ARRAY_BUFFER
    const val COPY_WRITE_BUFFER = Gl.COPY_WRITE_BUFFER
    const val UNIFORM_BUFFER = Gl.UNIFORM_BUFFER
    const val STREAM_DRAW = Gl.STREAM_DRAW
    const val STATIC_DRAW = Gl.STATIC_DRAW
    const val DYNAMIC_DRAW = Gl.DYNAMIC_DRAW

    const val FRAMEBUFFER = Gl.FRAMEBUFFER
    const val READ_FRAMEBUFFER = Gl.READ_FRAMEBUFFER
    const val DRAW_FRAMEBUFFER = Gl.DRAW_FRAMEBUFFER
    const val FRAMEBUFFER_COMPLETE = Gl.FRAMEBUFFER_COMPLETE
    const val COLOR_ATTACHMENT0 = Gl.COLOR_ATTACHMENT0
    const val DEPTH_ATTACHMENT = Gl.DEPTH_ATTACHMENT

    const val FRAGMENT_SHADER = Gl.FRAGMENT_SHADER
    const val VERTEX_SHADER = Gl.VERTEX_SHADER
    const val COMPILE_STATUS = Gl.COMPILE_STATUS
    const val LINK_STATUS = Gl.LINK_STATUS
    const val INVALID_INDEX = Gl.INVALID_INDEX

    const val QUERY_RESULT = Gl.QUERY_RESULT
    const val QUERY_RESULT_AVAILABLE = Gl.QUERY_RESULT_AVAILABLE
    /** EXT_disjoint_timer_query. */
    const val TIME_ELAPSED_EXT = Gl.TIME_ELAPSED
}
