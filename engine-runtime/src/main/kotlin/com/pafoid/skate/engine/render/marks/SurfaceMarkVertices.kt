package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import org.joml.Vector3f
import org.joml.Vector3fc

/** One end of a mark segment, across the direction of travel. */
internal class MarkEdge {
    val left = Vector3f()
    val right = Vector3f()
    var darkness = 0f

    /** [halfAcross] goes from the middle to the right side. */
    fun place(point: Vector3fc, normal: Vector3fc, halfAcross: Vector3fc, darkness: Float) {
        point.fma(LIFT, normal, right).add(halfAcross)
        right.fma(-2f, halfAcross, left)
        this.darkness = darkness
    }

    fun set(other: MarkEdge) {
        left.set(other.left)
        right.set(other.right)
        darkness = other.darkness
    }

    private companion object {
        /** Metres above the contact, because the drawn mesh is not exactly the collider. */
        const val LIFT = 0.01f
    }
}

/**
 * World-space quads, four vertices per segment in the order `QuadStream.quadIndices` expects, counter-clockwise seen
 * from above the surface.
 */
internal object SurfaceMarkVertices {
    const val POSITION_LOCATION = 0

    /** -1 on the left side, 1 on the right. */
    const val ACROSS_LOCATION = 1
    const val DARKNESS_LOCATION = 2

    const val FLOATS_PER_VERTEX = 5
    const val FLOATS_PER_SEGMENT = VERTICES_PER_QUAD * FLOATS_PER_VERTEX
    const val ACROSS_OFFSET = 3
    const val DARKNESS_OFFSET = 4

    val LAYOUT = VertexLayoutDesc(listOf(
        VertexBinding(FLOATS_PER_VERTEX * Float.SIZE_BYTES, listOf(
            VertexAttribute(POSITION_LOCATION, AttributeType.VEC3, 0),
            VertexAttribute(ACROSS_LOCATION, AttributeType.FLOAT, ACROSS_OFFSET * Float.SIZE_BYTES),
            VertexAttribute(DARKNESS_LOCATION, AttributeType.FLOAT, DARKNESS_OFFSET * Float.SIZE_BYTES),
        )),
    ))

    fun write(from: MarkEdge, to: MarkEdge, out: FloatArray, offset: Int) {
        vertex(to.left, -1f, to.darkness, out, offset)
        vertex(to.right, 1f, to.darkness, out, offset + FLOATS_PER_VERTEX)
        vertex(from.right, 1f, from.darkness, out, offset + 2 * FLOATS_PER_VERTEX)
        vertex(from.left, -1f, from.darkness, out, offset + 3 * FLOATS_PER_VERTEX)
    }

    fun fadeEnd(out: FloatArray, offset: Int) {
        out[offset + DARKNESS_OFFSET] = 0f
        out[offset + FLOATS_PER_VERTEX + DARKNESS_OFFSET] = 0f
    }

    private fun vertex(at: Vector3f, across: Float, darkness: Float, out: FloatArray, offset: Int) {
        out[offset] = at.x
        out[offset + 1] = at.y
        out[offset + 2] = at.z
        out[offset + ACROSS_OFFSET] = across
        out[offset + DARKNESS_OFFSET] = darkness
    }
}
