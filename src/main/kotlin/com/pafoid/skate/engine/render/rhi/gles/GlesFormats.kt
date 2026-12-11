package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Topology
import com.pafoid.skate.engine.render.rhi.Wrap

/** (internal format, pixel format, component type) of a `glTexImage` call. */
data class GlesTexFormat(val internal: Int, val format: Int, val type: Int)

/** GL ES enums for RHI descriptors, with the GL ES 3.2 differences from desktop GL 3.3 (TLG-12 §2); pure. */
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
     * cooking). An RGB32F render target attachment is RGBA32F: GL ES renders to no three-channel float format.
     */
    fun texture(format: PixelFormat, attachment: Boolean = false): GlesTexFormat = when (format) {
        PixelFormat.R8 -> GlesTexFormat(Gles.R8, Gles.RED, Gles.UNSIGNED_BYTE)
        PixelFormat.RGB8 -> GlesTexFormat(Gles.RGB8, Gles.RGB, Gles.UNSIGNED_BYTE)
        PixelFormat.RGBA8, PixelFormat.COMPRESSED_RGBA -> GlesTexFormat(Gles.RGBA8, Gles.RGBA, Gles.UNSIGNED_BYTE)
        PixelFormat.SRGBA8, PixelFormat.COMPRESSED_SRGBA -> GlesTexFormat(Gles.SRGB8_ALPHA8, Gles.RGBA, Gles.UNSIGNED_BYTE)
        PixelFormat.RGB32F ->
            if (attachment) GlesTexFormat(Gles.RGBA32F, Gles.RGBA, Gles.FLOAT) else GlesTexFormat(Gles.RGB32F, Gles.RGB, Gles.FLOAT)
        PixelFormat.RGBA16F -> GlesTexFormat(Gles.RGBA16F, Gles.RGBA, Gles.FLOAT)
        PixelFormat.DEPTH32F -> GlesTexFormat(Gles.DEPTH_COMPONENT32F, Gles.DEPTH_COMPONENT, Gles.FLOAT)
    }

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
