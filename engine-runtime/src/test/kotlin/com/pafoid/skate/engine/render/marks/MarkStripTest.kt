package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.render.marks.SurfaceMarkVertices.ACROSS_OFFSET
import com.pafoid.skate.engine.render.marks.SurfaceMarkVertices.DARKNESS_OFFSET
import com.pafoid.skate.engine.render.marks.SurfaceMarkVertices.FLOATS_PER_SEGMENT
import com.pafoid.skate.engine.render.marks.SurfaceMarkVertices.FLOATS_PER_VERTEX
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

class MarkStripTest {
    private val marks = MarkRing(BUDGET, FLOATS_PER_SEGMENT)
    private val strip = marks.strip(0.2f)

    private fun add(x: Float, z: Float, darkness: Float = 0.6f, y: Float = 0f, normal: Vector3f = UP) =
        strip.add(Vector3f(x, y, z), normal, darkness)

    private fun vertex(segment: Int, corner: Int): Int = segment * FLOATS_PER_SEGMENT + corner * FLOATS_PER_VERTEX

    private fun position(segment: Int, corner: Int): Vector3f = Vector3f(marks.vertices, vertex(segment, corner))

    private fun Vector3f(from: FloatArray, at: Int) = Vector3f(from[at], from[at + 1], from[at + 2])

    private fun darkness(segment: Int, corner: Int): Float = marks.vertices[vertex(segment, corner) + DARKNESS_OFFSET]

    private fun assertNear(expected: Vector3f, actual: Vector3f, message: String = "") =
        assertTrue(expected.distance(actual) < 1e-4f, "$message expected $expected, was $actual")

    /** Counter-clockwise from above, as `QuadStream` turns the corners into triangles. */
    private fun up(segment: Int): Float {
        val topLeft = position(segment, 0)
        val bottomRight = position(segment, 2)
        val bottomLeft = position(segment, 3)
        return bottomRight.sub(bottomLeft).cross(topLeft.sub(bottomLeft)).y
    }

    @Test
    fun Add_OnePoint_DrawsNothingYet() {
        add(0f, 0f)
        assertEquals(0, marks.segmentCount)
    }

    @Test
    fun Add_Forward_LaysAQuadAsWideAsTheStripJustOverTheSurface() {
        add(0f, 0f)
        add(0f, -0.4f)
        assertEquals(1, marks.segmentCount)
        val corners = List(4) { position(0, it) }
        assertNear(Vector3f(-0.1f, 0.01f, -0.4f), corners[0])
        assertNear(Vector3f(0.1f, 0.01f, -0.4f), corners[1])
        assertNear(Vector3f(0.1f, 0.01f, 0f), corners[2])
        assertNear(Vector3f(-0.1f, 0.01f, 0f), corners[3])
        assertEquals(listOf(-1f, 1f, 1f, -1f), List(4) { marks.vertices[vertex(0, it) + ACROSS_OFFSET] })
        assertTrue(up(0) > 0f)
    }

    @Test
    fun Add_ShortSteps_GrowOneSegmentAndTinyOnesWait() {
        for (i in 0..4) add(0f, -0.1f * i)
        assertEquals(1, marks.segmentCount)
        val revision = marks.revision
        add(0f, -0.42f)
        assertEquals(revision, marks.revision)
        assertEquals(-0.4f, position(0, 0).z, 1e-4f)
    }

    @Test
    fun Add_ThroughABend_SegmentsShareTheirEdges() {
        for (i in 0..60) add(8f * cos(0.03f * i), 8f * sin(0.03f * i))
        assertTrue(marks.segmentCount in 20..40, "${marks.segmentCount} segments")
        for (s in 1 until marks.segmentCount) {
            assertNear(position(s - 1, 0), position(s, 3), "left of $s")
            assertNear(position(s - 1, 1), position(s, 2), "right of $s")
            assertTrue(up(s) > 0f, "segment $s is upside down")
        }
    }

    @Test
    fun Add_OnAWall_TheStripLiesInTheWall() {
        val normal = Vector3f(0f, 0f, 1f)
        add(0f, 0f, normal = normal)
        add(0.6f, 0f, normal = Vector3f(0f, 0f, 3f))
        val zs = List(4) { position(0, it).z }
        zs.forEach { assertEquals(0.01f, it, 1e-4f) }
        assertEquals(0.2f, position(0, 0).distance(position(0, 1)), 1e-4f)
    }

    @Test
    fun Strip_FadesInAtItsStartAndOutAtItsEnd() {
        for (i in 0..3) add(0f, -0.6f * i)
        assertEquals(3, marks.segmentCount)
        assertEquals(0f, darkness(0, 2))
        assertEquals(listOf(0.6f, 0.6f, 0.6f), List(3) { darkness(it, 0) })
        strip.end()
        assertEquals(listOf(0f, 0f), listOf(darkness(2, 0), darkness(2, 1)))
        assertEquals(0.6f, darkness(2, 2))
    }

    @Test
    fun End_OneSegment_StaysVisible() {
        add(0f, 0f)
        add(0f, -0.6f)
        strip.end()
        assertEquals(0.6f, darkness(0, 0))
    }

    @Test
    fun Add_NoDarknessOrNoContact_EndsTheStrip() {
        for (stop in listOf({ add(0f, -1.4f, darkness = 0f) }, { add(0f, 0f, normal = Vector3f()) })) {
            strip.end()
            marks.clear()
            add(0f, 0f)
            add(0f, -0.6f)
            add(0f, -1.2f)
            stop()
            add(0f, -1.6f)
            assertEquals(2, marks.segmentCount)
            assertEquals(0f, darkness(1, 0))
            add(0f, -2.2f)
            assertEquals(-1.6f, position(2, 2).z, 1e-4f)
        }
    }

    @Test
    fun Add_AfterAJumpOrOverASharpEdge_StartsANewStrip() {
        add(0f, 0f)
        add(0f, -0.6f)
        add(0f, -50f)
        assertEquals(1, marks.segmentCount)
        add(0f, -50.6f)
        assertEquals(-50f, position(1, 2).z, 1e-4f)
        add(0f, -51f, normal = Vector3f(0f, 0f, 1f))
        assertEquals(2, marks.segmentCount)
    }

    @Test
    fun Add_BackOverTheStrip_KeepsItAndNeverTwistsAQuad() {
        add(0f, 0f)
        add(0f, -0.4f)
        add(0f, -0.2f)
        add(0f, 0.3f)
        assertEquals(-0.4f, position(0, 0).z, 1e-4f)
        assertEquals(-0.4f, position(1, 2).z, 1e-4f)
        assertEquals(0.3f, position(1, 0).z, 1e-4f)
        assertEquals(2, marks.segmentCount)
        assertTrue(up(0) > 0f && up(1) > 0f)
        assertEquals(0.2f, position(1, 0).distance(position(1, 1)), 1e-4f)
    }

    @Test
    fun Darkness_IsCappedAtBlack() {
        add(0f, 0f, 3f)
        add(0f, -0.6f, 3f)
        assertEquals(1f, darkness(0, 0))
    }

    @Test
    fun Segments_PastTheCap_ReplaceTheOldest() {
        val laid = BUDGET + 3
        for (i in 0..laid) add(0f, -i.toFloat())
        assertEquals(BUDGET, marks.segmentCount)
        val ends = List(marks.segmentCount) { -position(it, 0).z }
        assertEquals((4..laid).map { it.toFloat() }, ends.sorted())
        assertEquals(BUDGET * FLOATS_PER_SEGMENT, marks.vertices.size)
    }

    @Test
    fun Segments_AStripWhoseSegmentWasReplaced_LeavesTheNewOneAlone() {
        add(0f, 0f)
        add(0f, -0.6f)
        add(0f, -0.9f)
        val other = marks.strip(0.3f)
        for (i in 0..BUDGET) other.add(Vector3f(5f, 0f, -i.toFloat()), UP, 0.5f)
        val before = marks.vertices.copyOf()
        strip.end()
        assertTrue(before.contentEquals(marks.vertices))
    }

    @Test
    fun Clear_DropsEveryMark_AndAStripGoesOn() {
        for (i in 0..5) add(0f, -0.4f * i)
        val revision = marks.revision
        marks.clear()
        assertEquals(0, marks.segmentCount)
        assertTrue(marks.revision != revision)
        add(0f, -2.4f)
        assertEquals(1, marks.segmentCount)
        assertEquals(-2.4f, position(0, 0).z, 1e-4f)
    }

    @Test
    fun Strip_WithoutAWidth_IsRefused() {
        assertThrows(IllegalArgumentException::class.java) { marks.strip(0f) }
    }

    private companion object {
        const val BUDGET = 40
        val UP = Vector3f(0f, 1f, 0f)
    }
}
