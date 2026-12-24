package com.pafoid.skate.engine.render.cloth

import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sin

private const val ROWS = 4
private const val COLUMNS = 5

class ClothSheetMeshTest {
    private val mesh = ClothSheetMesh(ROWS, COLUMNS)
    private val steps = ClothSheetMesh.stepsFor(ROWS * COLUMNS)
    private val width = (COLUMNS - 1) * steps + 1
    private val layer = mesh.positions.size / 6

    private fun particles(world: Matrix4f, depth: (Int, Int) -> Float = { _, _ -> 0f }): FloatArray {
        val out = FloatArray(ROWS * COLUMNS * 3)
        val p = Vector3f()
        for (r in 0 until ROWS) for (c in 0 until COLUMNS) {
            world.transformPosition(p.set(c * 0.25f - 0.5f, -r * 0.3f, depth(r, c)))
            val o = (r * COLUMNS + c) * 3
            out[o] = p.x; out[o + 1] = p.y; out[o + 2] = p.z
        }
        return out
    }

    private fun FloatArray.at(i: Int) = Vector3f(this[i * 3], this[i * 3 + 1], this[i * 3 + 2])

    private fun assertNear(expected: Vector3f, actual: Vector3f, message: String) =
        assertTrue(expected.distance(actual) < 1e-4f, "$message: expected $expected, got $actual")

    @Test
    fun ClothSheetMesh_PassesThroughEveryParticleOnBothLayers() {
        val world = Matrix4f().translation(40f, 3f, -7f).rotateY(0.7f)
        val points = particles(world) { r, c -> 0.1f * sin(r * 1.3f + c * 0.9f) }
        assertTrue(mesh.update(points, world))
        for (r in 0 until ROWS) for (c in 0 until COLUMNS) {
            val i = r * steps * width + c * steps
            for (vertex in listOf(i, layer + i)) {
                val shown = world.transformPosition(mesh.positions.at(vertex))
                assertNear(points.at(r * COLUMNS + c), shown, "row $r column $c")
            }
        }
    }

    @Test
    fun ClothSheetMesh_ImageStartsAtThePinnedEdge() {
        assertEquals(listOf(0f, 0f), mesh.uvs.toList().subList(0, 2))
        assertEquals(listOf(1f, 1f), mesh.uvs.toList().subList(layer * 2 - 2, layer * 2))
        assertEquals(mesh.uvs.toList().subList(0, layer * 2), mesh.uvs.toList().subList(layer * 2, layer * 4))
    }

    @Test
    fun ClothSheetMesh_EveryTriangleFacesTheWayItsNormalsPoint_EvenMirroredAndStretched() {
        val worlds = listOf(
            Matrix4f(),
            Matrix4f().rotateXYZ(0.4f, 1.1f, 2f).scale(3f, 0.5f, 0.2f),
            Matrix4f().scale(-1f, 1f, 1f),
        )
        for (world in worlds) {
            assertTrue(mesh.update(particles(world) { r, c -> 0.05f * sin(r + c * 1.5f) }, world))
            for (t in mesh.indices.indices step 3) {
                val (a, b, c) = (0..2).map { world.transformPosition(mesh.positions.at(mesh.indices[t + it])) }
                val face = b.sub(a, Vector3f()).cross(c.sub(a, Vector3f())).normalize()
                val normal = world.transformDirection(mesh.normals.at(mesh.indices[t])).normalize()
                assertTrue(face.dot(normal) > 0.7f, "triangle ${t / 3}: ${face.dot(normal)}")
            }
            assertNear(mesh.normals.at(3).negate(), mesh.normals.at(layer + 3), "the back is lit from behind")
        }
    }

    @Test
    fun ClothSheetMesh_ObjectScaledToNothing_KeepsTheLastShape() {
        assertTrue(mesh.update(particles(Matrix4f()), Matrix4f()))
        val before = mesh.positions.copyOf()
        val flat = Matrix4f().scale(1f, 0f, 1f)
        assertFalse(mesh.update(particles(flat), flat))
        assertTrue(before.contentEquals(mesh.positions))
    }

    @Test
    fun ClothSheetMesh_ADenseGridIsSmoothedLess() {
        assertEquals(listOf(4, 2, 1), listOf(5 * 8, 16 * 16, 32 * 32).map(ClothSheetMesh::stepsFor))
        assertEquals(32 * 32 * 6, ClothSheetMesh(32, 32).positions.size)
    }
}
