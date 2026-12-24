package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector3f
import org.joml.Vector3fc
import org.joml.Vector4fc
import kotlin.math.abs

/** One world-space quad per hole, corners in the same order as [SurfaceMarkVertices]. */
internal object SurfaceHoleVertices {
    const val FLOATS_PER_VERTEX = 12
    const val NORMAL_OFFSET = 3
    const val TEXTURE_OFFSET = 6
    const val TINT_OFFSET = 8

    val LAYOUT = VertexLayoutDesc(listOf(
        VertexBinding(FLOATS_PER_VERTEX * Float.SIZE_BYTES, listOf(
            VertexAttribute(0, AttributeType.VEC3, 0),
            VertexAttribute(1, AttributeType.VEC3, NORMAL_OFFSET * Float.SIZE_BYTES),
            VertexAttribute(2, AttributeType.VEC2, TEXTURE_OFFSET * Float.SIZE_BYTES),
            VertexAttribute(3, AttributeType.VEC4, TINT_OFFSET * Float.SIZE_BYTES),
        )),
    ))

    /** Metres above the hit point: holes are small and seen up close, so less than a tyre mark. */
    private const val LIFT = 0.005f

    /** Nearer to vertical than this, a normal needs another axis to turn around. */
    private const val STEEP = 0.9f
    private val WORLD_RIGHT: Vector3fc = Vector3f(1f, 0f, 0f)

    private val right = Vector3f()
    private val up = Vector3f()
    private val center = Vector3f()

    /** [normal] has length 1; [turn] is in radians around it. */
    @Suppress("LongParameterList")
    fun write(
        point: Vector3fc, normal: Vector3fc, size: Float, turn: Float, texture: HoleTexture, tint: Vector4fc,
        out: FloatArray, offset: Int,
    ) {
        val axis = if (abs(normal.y()) < STEEP) WORLD_UP else WORLD_RIGHT
        axis.cross(normal, right).normalize(size / 2f).rotateAxis(turn, normal.x(), normal.y(), normal.z())
        normal.cross(right, up)
        point.fma(LIFT, normal, center)
        for (corner in 0 until VERTICES_PER_QUAD) {
            val across = if (corner == 1 || corner == 2) 1f else -1f
            val along = if (corner < 2) 1f else -1f
            val at = offset + corner * FLOATS_PER_VERTEX
            out[at] = center.x + across * right.x + along * up.x
            out[at + 1] = center.y + across * right.y + along * up.y
            out[at + 2] = center.z + across * right.z + along * up.z
            out[at + NORMAL_OFFSET] = normal.x()
            out[at + NORMAL_OFFSET + 1] = normal.y()
            out[at + NORMAL_OFFSET + 2] = normal.z()
            out[at + TEXTURE_OFFSET] = texture.u + if (across > 0f) HoleTexture.CELL_SIZE else 0f
            out[at + TEXTURE_OFFSET + 1] = texture.v + if (along < 0f) HoleTexture.CELL_SIZE else 0f
            out[at + TINT_OFFSET] = tint.x()
            out[at + TINT_OFFSET + 1] = tint.y()
            out[at + TINT_OFFSET + 2] = tint.z()
            out[at + TINT_OFFSET + 3] = tint.w()
        }
    }
}
