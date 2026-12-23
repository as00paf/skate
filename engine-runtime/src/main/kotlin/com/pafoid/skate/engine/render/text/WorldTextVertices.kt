package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.render.rhi.AttributeType
import com.pafoid.skate.engine.render.rhi.VertexAttribute
import com.pafoid.skate.engine.render.rhi.VertexBinding
import com.pafoid.skate.engine.render.rhi.VertexLayoutDesc
import com.pafoid.skate.engine.utils.EntityIdEncoder
import org.joml.Matrix4fc

/**
 * World-space glyph quads: four vertices per glyph, top-left, top-right, bottom-right, bottom-left, which
 * `QuadStream.quadIndices` turns into triangles that wind counter-clockwise on the side the text is read from.
 */
object WorldTextVertices {
    const val POSITION_LOCATION = 0
    const val UV_LOCATION = 1
    const val COLOR_LOCATION = 2
    const val OUTLINE_LOCATION = 3
    const val ENTITY_ID_LOCATION = 4

    const val FLOATS_PER_VERTEX = 11
    const val FLOATS_PER_GLYPH = 4 * FLOATS_PER_VERTEX

    private const val UV_OFFSET = 3
    private const val COLOR_OFFSET = 5
    private const val OUTLINE_OFFSET = 9
    private const val ENTITY_ID_OFFSET = 10

    val LAYOUT = VertexLayoutDesc(listOf(
        VertexBinding(FLOATS_PER_VERTEX * Float.SIZE_BYTES, listOf(
            VertexAttribute(POSITION_LOCATION, AttributeType.VEC3, 0),
            VertexAttribute(UV_LOCATION, AttributeType.VEC2, UV_OFFSET * Float.SIZE_BYTES),
            VertexAttribute(COLOR_LOCATION, AttributeType.VEC4, COLOR_OFFSET * Float.SIZE_BYTES),
            VertexAttribute(OUTLINE_LOCATION, AttributeType.FLOAT, OUTLINE_OFFSET * Float.SIZE_BYTES),
            VertexAttribute(ENTITY_ID_LOCATION, AttributeType.FLOAT, ENTITY_ID_OFFSET * Float.SIZE_BYTES),
        )),
    ))

    /**
     * Writes [label]'s glyphs placed by [model] into [out] from [offset] and returns the offset after them. [fade]
     * multiplies the alpha of the colour; the entity id is encoded for the picking target.
     */
    fun write(label: WorldTextLabel, model: Matrix4fc, fade: Float, out: FloatArray, offset: Int): Int {
        val glyphs = label.block.glyphs
        val id = EntityIdEncoder.encode(label.entity.uId)
        var at = offset
        for (g in glyphs.indices step WorldTextBlock.FLOATS_PER_GLYPH) {
            for (corner in 0 until 4) {
                val right = isRight(corner)
                val bottom = isBottom(corner)
                place(model, glyphs[if (right) g + 2 else g], glyphs[if (bottom) g + 1 else g + 3], out, at)
                out[at + UV_OFFSET] = glyphs[if (right) g + 6 else g + 4]
                out[at + UV_OFFSET + 1] = glyphs[if (bottom) g + 7 else g + 5]
                out[at + COLOR_OFFSET] = label.color.x
                out[at + COLOR_OFFSET + 1] = label.color.y
                out[at + COLOR_OFFSET + 2] = label.color.z
                out[at + COLOR_OFFSET + 3] = label.color.w * fade
                out[at + OUTLINE_OFFSET] = label.outline
                out[at + ENTITY_ID_OFFSET] = id
                at += FLOATS_PER_VERTEX
            }
        }
        return at
    }

    /** One quad over [label]'s bounds, for picking: only the position and the entity id are set. */
    fun writeBounds(label: WorldTextLabel, model: Matrix4fc, out: FloatArray, offset: Int): Int {
        val block = label.block
        val id = EntityIdEncoder.encode(label.entity.uId)
        out.fill(0f, offset, offset + FLOATS_PER_GLYPH)
        for (corner in 0 until 4) {
            val at = offset + corner * FLOATS_PER_VERTEX
            val x = if (isRight(corner)) block.maxX else block.minX
            val y = if (isBottom(corner)) block.minY else block.maxY
            place(model, x, y, out, at)
            out[at + ENTITY_ID_OFFSET] = id
        }
        return offset + FLOATS_PER_GLYPH
    }

    private fun isRight(corner: Int) = corner == 1 || corner == 2

    private fun isBottom(corner: Int) = corner >= 2

    private fun place(model: Matrix4fc, x: Float, y: Float, out: FloatArray, at: Int) {
        out[at] = model.m00() * x + model.m10() * y + model.m30()
        out[at + 1] = model.m01() * x + model.m11() * y + model.m31()
        out[at + 2] = model.m02() * x + model.m12() * y + model.m32()
    }
}
