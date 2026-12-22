package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.BlendFactor
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.CompareFunc
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Topology
import com.pafoid.skate.engine.render.rhi.Wrap

/** RHI enums to the GL values GL 3.3 and GL ES 3.0 share. Texture formats differ and stay per backend. */
internal object GlEnums {
    fun usage(update: BufferUpdate): Int = when (update) {
        BufferUpdate.STATIC -> Gl.STATIC_DRAW
        BufferUpdate.DYNAMIC -> Gl.DYNAMIC_DRAW
        BufferUpdate.STREAM -> Gl.STREAM_DRAW
    }

    /** Never GL_ELEMENT_ARRAY_BUFFER, which is state of the bound VAO. */
    fun uploadTarget(usage: BufferUsage): Int = when (usage) {
        BufferUsage.VERTEX, BufferUsage.INSTANCE -> Gl.ARRAY_BUFFER
        BufferUsage.INDEX -> Gl.COPY_WRITE_BUFFER
        BufferUsage.UNIFORM -> Gl.UNIFORM_BUFFER
    }

    fun textureTarget(type: TextureType): Int = when (type) {
        TextureType.TEXTURE_2D -> Gl.TEXTURE_2D
        TextureType.TEXTURE_2D_ARRAY -> Gl.TEXTURE_2D_ARRAY
        TextureType.CUBE -> Gl.TEXTURE_CUBE_MAP
        TextureType.TEXTURE_3D -> Gl.TEXTURE_3D
    }

    fun filter(filter: Filter): Int = when (filter) {
        Filter.NEAREST -> Gl.NEAREST
        Filter.LINEAR -> Gl.LINEAR
        Filter.NEAREST_MIPMAP_LINEAR -> Gl.NEAREST_MIPMAP_LINEAR
        Filter.LINEAR_MIPMAP_LINEAR -> Gl.LINEAR_MIPMAP_LINEAR
    }

    fun wrap(wrap: Wrap): Int = when (wrap) {
        Wrap.REPEAT -> Gl.REPEAT
        Wrap.CLAMP_TO_EDGE -> Gl.CLAMP_TO_EDGE
    }

    fun compare(func: CompareFunc): Int = when (func) {
        CompareFunc.NEVER -> Gl.NEVER
        CompareFunc.LESS -> Gl.LESS
        CompareFunc.EQUAL -> Gl.EQUAL
        CompareFunc.LESS_EQUAL -> Gl.LEQUAL
        CompareFunc.GREATER -> Gl.GREATER
        CompareFunc.NOT_EQUAL -> Gl.NOTEQUAL
        CompareFunc.GREATER_EQUAL -> Gl.GEQUAL
        CompareFunc.ALWAYS -> Gl.ALWAYS
    }

    fun blend(factor: BlendFactor): Int = when (factor) {
        BlendFactor.ZERO -> Gl.ZERO
        BlendFactor.ONE -> Gl.ONE
        BlendFactor.SRC_ALPHA -> Gl.SRC_ALPHA
        BlendFactor.ONE_MINUS_SRC_ALPHA -> Gl.ONE_MINUS_SRC_ALPHA
        BlendFactor.DST_ALPHA -> Gl.DST_ALPHA
        BlendFactor.ONE_MINUS_DST_ALPHA -> Gl.ONE_MINUS_DST_ALPHA
    }

    fun topology(topology: Topology): Int = when (topology) {
        Topology.TRIANGLES -> Gl.TRIANGLES
        Topology.TRIANGLE_STRIP -> Gl.TRIANGLE_STRIP
        Topology.LINES -> Gl.LINES
    }
}
