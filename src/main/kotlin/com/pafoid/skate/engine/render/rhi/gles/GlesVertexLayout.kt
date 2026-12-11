package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc

/** GL ES has no layout object: the description is applied when a [GlesVertexInput] (VAO) is built. */
internal class GlesVertexLayout(override val desc: VertexLayoutDesc) : RhiVertexLayout {
    val pointers: List<GlesAttribPointer> = GlesAttribPointer.of(desc)
    override fun close() {}
}

/** One `glVertexAttrib(I)Pointer` call, derived from a [VertexLayoutDesc]; pure for tests. */
internal data class GlesAttribPointer(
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
        fun of(desc: VertexLayoutDesc): List<GlesAttribPointer> = desc.bindings.flatMapIndexed { b, binding ->
            binding.attributes.map { a ->
                GlesAttribPointer(
                    b, a.location, a.type.components, if (a.type.isInteger) Gles.INT else Gles.FLOAT, a.type.isInteger,
                    binding.stride, a.offset.toLong(), if (binding.perInstance) 1 else 0,
                )
            }
        }
    }
}
