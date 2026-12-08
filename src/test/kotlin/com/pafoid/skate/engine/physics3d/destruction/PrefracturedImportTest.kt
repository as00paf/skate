package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.assets.data.models.MeshPart
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-29b: `.skfracture` data from a pre-fractured model, and its file format. */
class PrefracturedImportTest {

    /**
     * A box from [min] to [max] as an exporter writes it: 4 vertices per face (split at the seams like UVs split
     * them), two outward triangles per face; [flip] reverses the winding.
     */
    private fun box(name: String, min: Vector3f, max: Vector3f, flip: Boolean = false): MeshPart {
        val faces = listOf(
            // Each face: 4 corners counter-clockwise seen from outside
            listOf(Vector3f(max.x, min.y, min.z), Vector3f(max.x, max.y, min.z), Vector3f(max.x, max.y, max.z), Vector3f(max.x, min.y, max.z)),
            listOf(Vector3f(min.x, min.y, max.z), Vector3f(min.x, max.y, max.z), Vector3f(min.x, max.y, min.z), Vector3f(min.x, min.y, min.z)),
            listOf(Vector3f(min.x, max.y, min.z), Vector3f(min.x, max.y, max.z), Vector3f(max.x, max.y, max.z), Vector3f(max.x, max.y, min.z)),
            listOf(Vector3f(min.x, min.y, max.z), Vector3f(min.x, min.y, min.z), Vector3f(max.x, min.y, min.z), Vector3f(max.x, min.y, max.z)),
            listOf(Vector3f(min.x, min.y, max.z), Vector3f(max.x, min.y, max.z), Vector3f(max.x, max.y, max.z), Vector3f(min.x, max.y, max.z)),
            listOf(Vector3f(max.x, min.y, min.z), Vector3f(min.x, min.y, min.z), Vector3f(min.x, max.y, min.z), Vector3f(max.x, max.y, min.z)),
        )
        val vertices = faces.flatten().flatMap { listOf(it.x, it.y, it.z) }.toFloatArray()
        val indices = (0 until 6).flatMap { f ->
            val b = f * 4
            if (flip) listOf(b, b + 2, b + 1, b, b + 3, b + 2) else listOf(b, b + 1, b + 2, b, b + 2, b + 3)
        }.toIntArray()
        return MeshPart(vertices = vertices, indices = indices, name = name)
    }

    @Test
    fun Build_CubeCutInTwo_PiecesWithHullsVolumesAndCentres() {
        val left = box("Cube_cell.001", Vector3f(-1f, 0f, -1f), Vector3f(0f, 2f, 1f))
        val right = box("Cube_cell.002", Vector3f(0f, 0f, -1f), Vector3f(1f, 2f, 1f), flip = true)

        val result = PrefracturedImport.build(listOf(left, right), "guid-cube", interiorMaterial = "Inside")

        val pieces = result.data.pieces
        assertEquals(listOf("Cube_cell.001", "Cube_cell.002"), pieces.map { it.meshPart })
        assertEquals(listOf(0, 1), pieces.map { it.partIndex })
        assertEquals(4f, pieces[0].volume, 1e-4f)
        assertEquals(4f, pieces[1].volume, 1e-4f, "the winding does not change the volume")
        assertTrue(pieces[0].center.equals(Vector3f(-0.5f, 1f, 0f), 1e-4f), "${pieces[0].center}")
        assertTrue(pieces[1].center.equals(Vector3f(0.5f, 1f, 0f), 1e-4f), "${pieces[1].center}")
        assertEquals(8, pieces[0].hull.size, "a box's hull is its 8 corners")
        assertEquals(8f, result.data.totalVolume, 1e-4f)
        assertEquals("guid-cube", result.data.model)
        assertEquals("Inside", result.data.interiorMaterial)
        assertTrue(result.skipped.isEmpty() && result.approximated.isEmpty())
    }

    @Test
    fun Build_PieceMasses_FollowVolumeShares() {
        val big = box("big", Vector3f(0f), Vector3f(3f, 1f, 1f))
        val small = box("small", Vector3f(3f, 0f, 0f), Vector3f(4f, 1f, 1f))
        val data = PrefracturedImport.build(listOf(big, small), "m").data

        assertEquals(15f, data.massOf(data.pieces[0], 20f), 1e-3f)
        assertEquals(5f, data.massOf(data.pieces[1], 20f), 1e-3f)
    }

    @Test
    fun Build_OpenSurface_UsesItsBoundingBox() {
        val closed = box("open", Vector3f(0f), Vector3f(2f, 1f, 1f))
        // Drop the last face: the box is open
        val open = MeshPart(vertices = closed.vertices, indices = closed.indices.copyOf(30), name = "open")

        val result = PrefracturedImport.build(listOf(open), "m")

        assertEquals(listOf("open"), result.approximated)
        assertEquals(2f, result.data.pieces.single().volume, 1e-4f)
        assertTrue(result.data.pieces.single().center.equals(Vector3f(1f, 0.5f, 0.5f), 1e-4f))
    }

    @Test
    fun Build_PartWithoutEnoughPoints_IsSkipped() {
        val line = MeshPart(vertices = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f), indices = intArrayOf(0, 1, 2))
        val result = PrefracturedImport.build(listOf(box("a", Vector3f(0f), Vector3f(1f)), line), "m")

        assertEquals(listOf("#1"), result.skipped)
        assertEquals(1, result.data.pieces.size)
    }

    @Test
    fun Build_AnchoredPieces_FollowTheNameRuleOrTheCaller() {
        val parts = listOf(box("Statue_base_ANCHOR", Vector3f(0f), Vector3f(1f)), box("Statue_head", Vector3f(0f, 1f, 0f), Vector3f(1f, 2f, 1f)))

        assertEquals(listOf(true, false), PrefracturedImport.build(parts, "m").data.pieces.map { it.anchored })
        assertEquals(listOf(false, true), PrefracturedImport.build(parts, "m") { it.endsWith("head") }.data.pieces.map { it.anchored })
    }

    @Test
    fun Build_ManyVertices_KeepsAtMostSixtyFourHullPoints() {
        // A 20 x 20 grid of boxes merged into one part: 400 * 24 vertices
        val boxes = (0 until 400).map { i -> box("", Vector3f((i % 20).toFloat(), (i / 20).toFloat() * 0.1f, 0f), Vector3f((i % 20) + 0.5f, (i / 20) * 0.1f + 0.05f, 0.5f + i * 0.001f)) }
        val merged = MeshPart(
            vertices = boxes.flatMap { it.vertices.toList() }.toFloatArray(),
            indices = boxes.flatMapIndexed { b, part -> part.indices.map { it + b * 24 } }.toIntArray(),
            name = "rubble",
        )
        val piece = PrefracturedImport.build(listOf(merged), "m").data.pieces.single()

        assertTrue(piece.hull.size <= FracturePiece.MAX_HULL_POINTS)
        assertTrue(piece.volume > 0f)
    }

    @Test
    fun Format_RoundTripsAndRefusesNewerVersions() {
        val data = PrefracturedImport.build(listOf(box("a", Vector3f(0f), Vector3f(1f))), "guid", "Inside").data
        val text = FractureFormat.encode(data)

        assertEquals(data, FractureFormat.decode(text))
        assertTrue(text.contains("\"meshPart\""))
        val newer = text.replace("\"version\": 1", "\"version\": 2")
        assertFalse(newer == text)
        assertThrows(IllegalArgumentException::class.java) { FractureFormat.decode(newer) }
        assertThrows(IllegalArgumentException::class.java) { FractureFormat.decode("{ \"pieces\": 3 }") }
    }
}
