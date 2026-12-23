package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.render.ui.QuadStream
import com.pafoid.skate.engine.utils.EntityIdEncoder
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class WorldTextLabelTest {
    private val font = testFont()
    private val eye = Vector3f(0f, 5f, 0f)

    private fun label(facing: WorldTextFacing, world: Matrix4f = Matrix4f(), size: Float = 1f) =
        WorldTextLabel(GameObject("sign"), font, WorldTextLayout.layout(font, "ab", 0f, 0f))
            .apply { place(world, facing, size) }

    private fun direction(m: Matrix4f, x: Float, y: Float, z: Float) = m.transformDirection(Vector3f(x, y, z))

    private fun assertVector(x: Float, y: Float, z: Float, actual: Vector3f) =
        assertTrue(actual.equals(Vector3f(x, y, z), 1e-4f), "expected ($x, $y, $z), got $actual")

    @Test
    fun WorldTextLabel_TransformFacing_KeepsTheObjectsPlaneAndScalesBySize() {
        val world = Matrix4f().translation(1f, 2f, 3f).scale(2f)
        val m = label(WorldTextFacing.TRANSFORM, world, size = 0.5f).modelMatrix(eye, Matrix4f())

        assertVector(1f, 2f, 3f, m.getTranslation(Vector3f()))
        assertVector(1f, 0f, 0f, direction(m, 1f, 0f, 0f))
        assertVector(0f, 1f, 0f, direction(m, 0f, 1f, 0f))
    }

    @Test
    fun WorldTextLabel_FloorFacing_LiesFaceUpAndTurnsWithTheYaw() {
        val flat = label(WorldTextFacing.FLOOR).modelMatrix(eye, Matrix4f())
        assertVector(0f, 1f, 0f, direction(flat, 0f, 0f, 1f))
        assertVector(0f, 0f, -1f, direction(flat, 0f, 1f, 0f))

        val turned = label(WorldTextFacing.FLOOR, Matrix4f().rotateY((PI / 2).toFloat())).modelMatrix(eye, Matrix4f())
        assertVector(0f, 1f, 0f, direction(turned, 0f, 0f, 1f))
        assertVector(0f, 0f, -1f, direction(turned, 1f, 0f, 0f))
    }

    @Test
    fun WorldTextLabel_CameraFacing_TurnsAboutTheVerticalOnlyAndKeepsPositionAndScale() {
        val world = Matrix4f().translation(1f, 0f, 1f).rotateX(0.7f).scale(3f)
        val m = label(WorldTextFacing.CAMERA, world, size = 0.5f).modelMatrix(Vector3f(11f, 40f, 1f), Matrix4f())

        assertVector(1f, 0f, 1f, m.getTranslation(Vector3f()))
        assertVector(0f, 1.5f, 0f, direction(m, 0f, 1f, 0f))
        assertVector(1.5f, 0f, 0f, direction(m, 0f, 0f, 1f))
    }

    @Test
    fun WorldTextLabel_CameraStraightAbove_StaysFinite() {
        val m = label(WorldTextFacing.CAMERA).modelMatrix(Vector3f(0f, 9f, 0f), Matrix4f())
        assertTrue(m.isFinite)
    }

    @Test
    fun WorldTextVertices_WritesPlacedCornersColourFadeOutlineAndId() {
        val label = label(WorldTextFacing.TRANSFORM, Matrix4f().translation(10f, 0f, 5f), size = 2f)
        label.color.set(0.2f, 0.4f, 0.6f, 0.8f)
        label.outline = 0.5f
        val out = FloatArray(1 + 2 * WorldTextVertices.FLOATS_PER_GLYPH)

        assertEquals(out.size, WorldTextVertices.write(label, label.matrix, 0.5f, out, 1))
        val id = EntityIdEncoder.encode(label.entity.uId)
        val expected = listOf(10f - 0.2f, 0.2f, 5f, 0f, 0f, 0.2f, 0.4f, 0.6f, 0.4f, 0.5f, id)
        expected.forEachIndexed { i, v -> assertEquals(v, out[1 + i], 1e-5f, "value $i") }
        val bottomRight = 1 + 2 * WorldTextVertices.FLOATS_PER_VERTEX
        assertEquals(10f + 1.2f, out[bottomRight], 1e-5f)
        assertEquals(-2.2f, out[bottomRight + 1], 1e-5f)
        assertEquals(0.14f, out[bottomRight + 3], 1e-5f)
        assertEquals(0.48f, out[bottomRight + 4], 1e-5f)
    }

    @Test
    fun WorldTextVertices_WindCounterClockwiseOnTheReadingSide() {
        val label = label(WorldTextFacing.TRANSFORM)
        val out = FloatArray(2 * WorldTextVertices.FLOATS_PER_GLYPH)
        WorldTextVertices.write(label, label.matrix, 1f, out, 0)
        fun corner(i: Int): Vector3f {
            val at = i * WorldTextVertices.FLOATS_PER_VERTEX
            return Vector3f(out[at], out[at + 1], out[at + 2])
        }

        QuadStream.quadIndices(2).toList().chunked(3).forEach { (a, b, c) ->
            val normal = corner(b).sub(corner(a)).cross(corner(c).sub(corner(a)))
            assertTrue(normal.z > 0f, "triangle $a $b $c faces away")
        }
    }

    @Test
    fun WorldTextVertices_BoundsQuadCoversTheLinesAndCarriesTheId() {
        val label = label(WorldTextFacing.TRANSFORM, Matrix4f().translation(10f, 0f, 5f), size = 2f)
        val out = FloatArray(1 + WorldTextVertices.FLOATS_PER_GLYPH) { 7f }

        assertEquals(out.size, WorldTextVertices.writeBounds(label, label.matrix, out, 1))
        val corners = List(4) { 1 + it * WorldTextVertices.FLOATS_PER_VERTEX }
        assertEquals(listOf(10f to 0f, 13f to 0f, 13f to -2f, 10f to -2f), corners.map { out[it] to out[it + 1] })
        val id = EntityIdEncoder.encode(label.entity.uId)
        assertTrue(corners.all { out[it + 2] == 5f && out[it + WorldTextVertices.FLOATS_PER_VERTEX - 1] == id })
    }

    @Test
    fun WorldTextVertices_LayoutCoversEveryFloatOfAVertexOnce() {
        val binding = WorldTextVertices.LAYOUT.bindings.single()
        assertEquals(WorldTextVertices.FLOATS_PER_VERTEX * 4, binding.stride)
        var offset = 0
        for (a in binding.attributes) {
            assertEquals(offset, a.offset, "location ${a.location}")
            offset += a.type.components * 4
        }
        assertEquals(binding.stride, offset)
    }
}
