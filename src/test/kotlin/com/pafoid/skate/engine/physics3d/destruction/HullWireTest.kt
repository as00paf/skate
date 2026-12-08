package com.pafoid.skate.engine.physics3d.destruction

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-29f: wireframes of piece hulls for the editor. */
class HullWireTest {
    private val cube = listOf(-1f, 1f).flatMap { x -> listOf(-1f, 1f).flatMap { y -> listOf(-1f, 1f).map { z -> Vector3f(x, y, z) } } }

    @Test
    fun Cube_TwelveEdges_NoFaceDiagonals() {
        val edges = HullWire.edges(cube)

        assertEquals(12, edges.size)
        // Every edge is 2 long: no diagonal of a face (2.83) or of the cube (3.46)
        edges.forEach { (a, b) -> assertEquals(2f, cube[a].distance(cube[b]), 1e-5f) }
        assertTrue(edges.all { (a, b) -> a < b })
    }

    @Test
    fun Tetrahedron_SixEdges_AndInnerPointsAreLeftOut() {
        val tetra = listOf(Vector3f(0f, 0f, 0f), Vector3f(1f, 0f, 0f), Vector3f(0f, 1f, 0f), Vector3f(0f, 0f, 1f))

        assertEquals(6, HullWire.edges(tetra).size)
        val withCentre = cube + Vector3f(0.1f, 0.2f, 0f)
        val edges = HullWire.edges(withCentre)
        assertEquals(12, edges.size)
        assertTrue(edges.none { (a, b) -> a == 8 || b == 8 })
    }

    @Test
    fun TooFewOrFlatPoints_NoEdges() {
        assertTrue(HullWire.edges(cube.take(3)).isEmpty())
        assertTrue(HullWire.edges(List(5) { Vector3f(1f) }).isEmpty())
    }

    @Test
    fun Of_CachesPerFracture() {
        val data = FractureData(pieces = listOf(FracturePiece("a", 0, cube, Vector3f(), 8f)))

        assertSame(HullWire.of(data), HullWire.of(data))
        assertEquals(12, HullWire.of(data).single().size)
    }
}
