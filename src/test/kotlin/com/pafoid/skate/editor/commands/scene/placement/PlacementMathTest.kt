package com.pafoid.skate.editor.commands.scene.placement

import com.pafoid.skate.engine.assets.data.models.MeshPart
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlacementMathTest {
    private val down = Vector3f(0f, -1f, 0f)

    @Test
    fun PathSpread_PlacesByLength_NotByPoint() {
        // A short first segment and a long second one: equal spacing ignores where the points are.
        val spots = PathSpread.positions(listOf(Vector3f(0f, 0f, 0f), Vector3f(1f, 0f, 0f), Vector3f(1f, 0f, 9f)), 3)
        val expected = listOf(Vector3f(0f, 0f, 0f), Vector3f(1f, 0f, 4f), Vector3f(1f, 0f, 9f))
        assertEquals(expected, spots.map { it.position })
        assertEquals(Vector3f(0f, 0f, 1f), spots[1].direction)
    }

    @Test
    fun PathSpread_EdgeCases() {
        assertTrue(PathSpread.positions(listOf(Vector3f()), 3).isEmpty())
        assertTrue(PathSpread.positions(listOf(Vector3f(), Vector3f(1f)), 0).isEmpty())
        val single = PathSpread.positions(listOf(Vector3f(), Vector3f(4f, 0f, 0f)), 1)
        assertEquals(listOf(Vector3f()), single.map { it.position })
        val same = PathSpread.positions(listOf(Vector3f(2f), Vector3f(2f)), 2)
        assertEquals(listOf(Vector3f(2f), Vector3f(2f)), same.map { it.position })
        assertEquals(Vector3f(), same[0].direction)
    }

    @Test
    fun RayMesh_HitsIndexedAndUnindexedTriangles_FromEitherSide() {
        val quad = floatArrayOf(-1f, 0f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, -1f, 0f, 1f)
        val indexed = MeshPart(vertices = quad, indices = intArrayOf(0, 1, 2, 0, 2, 3))
        assertEquals(5f, SurfaceProbe.rayMesh(Vector3f(0.5f, 5f, 0.5f), down, indexed), 1e-5f)
        assertEquals(5f, SurfaceProbe.rayMesh(Vector3f(-0.5f, 5f, 0.5f), down, indexed), 1e-5f)
        assertEquals(Float.MAX_VALUE, SurfaceProbe.rayMesh(Vector3f(3f, 5f, 0f), down, indexed))
        assertEquals(Float.MAX_VALUE, SurfaceProbe.rayMesh(Vector3f(0f, -1f, 0f), down, indexed), "below the face")

        val soup = MeshPart(vertices = floatArrayOf(-1f, 2f, -1f, -1f, 2f, 1f, 1f, 2f, 0f))
        assertEquals(1f, SurfaceProbe.rayMesh(Vector3f(0f, 3f, 0f), down, soup), 1e-5f)
    }

    @Test
    fun RayBox_EntersFromAbove_AndStartsInside() {
        val lo = Vector3f(-1f, -1f, -1f)
        val hi = Vector3f(1f, 1f, 1f)
        assertEquals(4f, SurfaceProbe.rayBox(Vector3f(0f, 5f, 0f), down, lo, hi), 1e-6f)
        assertEquals(0f, SurfaceProbe.rayBox(Vector3f(0f, 0f, 0f), down, lo, hi))
        assertEquals(Float.MAX_VALUE, SurfaceProbe.rayBox(Vector3f(2f, 5f, 0f), down, lo, hi))
        assertEquals(Float.MAX_VALUE, SurfaceProbe.rayBox(Vector3f(0f, -3f, 0f), down, lo, hi))
    }
}
