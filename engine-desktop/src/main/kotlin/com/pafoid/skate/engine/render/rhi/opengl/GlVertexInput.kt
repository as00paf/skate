package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.render.rhi.glcommon.Gl

/** GL has no layout object: the description is applied when the VAO is built. */
internal class GlVertexLayout(override val desc: VertexLayoutDesc) : RhiVertexLayout {
    val pointers: List<GlAttribPointer> = GlAttribPointer.of(desc)
    override fun close() {}
}

internal data class GlAttribPointer(
    val binding: Int,
    val location: Int,
    val components: Int,
    val glType: Int,
    val integer: Boolean,
    val stride: Int,
    val offset: Long,
    val divisor: Int,
) {
    companion object {
        fun of(desc: VertexLayoutDesc): List<GlAttribPointer> = desc.bindings.flatMapIndexed { b, binding ->
            binding.attributes.map { a ->
                GlAttribPointer(
                    b, a.location, a.type.components, if (a.type.isInteger) Gl.INT else Gl.FLOAT, a.type.isInteger,
                    binding.stride, a.offset.toLong(), if (binding.perInstance) 1 else 0,
                )
            }
        }
    }
}

/** Its VAO binds bypass the binding cache, which is invalidated afterwards. */
internal class GlVertexInput(
    device: OpenGlDevice,
    override val layout: GlVertexLayout,
    vertexBuffers: List<RhiBuffer>,
    indexBuffer: RhiBuffer?,
) : RhiVertexInput {
    private val api = device.api
    private val bindings = device.bindings
    val vao: Int = api.genVertexArray()
    private var closed = false

    init {
        require(vertexBuffers.size == layout.desc.bindings.size) {
            "Layout has ${layout.desc.bindings.size} bindings but got ${vertexBuffers.size} vertex buffers"
        }
        api.bindVertexArray(vao)
        var bound = -1
        for (p in layout.pointers) {
            if (p.binding != bound) {
                api.bindBuffer(Gl.ARRAY_BUFFER, (vertexBuffers[p.binding] as GlBuffer).id)
                bound = p.binding
            }
            if (p.integer) {
                api.vertexAttribIPointer(p.location, p.components, p.glType, p.stride, p.offset)
            } else {
                api.vertexAttribPointer(p.location, p.components, p.glType, false, p.stride, p.offset)
            }
            api.enableVertexAttribArray(p.location)
            if (p.divisor != 0) api.vertexAttribDivisor(p.location, p.divisor)
        }
        indexBuffer?.let { api.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, (it as GlBuffer).id) }
        api.bindVertexArray(0)
        bindings.invalidate()
    }

    override fun close() {
        if (closed) return
        closed = true
        api.deleteVertexArray(vao)
    }
}
