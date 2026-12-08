package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.physics3d.fracture.FractureMesh
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFracture
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFractureReference
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-53 (29h): the editor's fracture generator turns a runtime fracture into an OBJ and its `.skfracture` data. */
class FractureGeneratorTest {
    /** A 1 m crate, its bottom half in material slot 1 ("Metal"), the rest slot 0 ("Wood"). */
    private val crate: FractureMesh = RuntimeBreakMathTest.centred(RuntimeFractureReference.block(4, 0.25f)).let { m ->
        val slots = IntArray(m.indices.size / 3) { t ->
            val y = (0 until 3).sumOf { k -> m.positions[m.indices[t * 3 + k] * 3 + 1].toDouble() } / 3
            if (y < 0.0) 1 else 0
        }
        FractureMesh(m.positions, m.normals, m.uvs, m.indices, slots)
    }
    private val materials = listOf("Wood", "Metal")

    private fun generate(settings: FractureGenerator.Settings = FractureGenerator.Settings(pieces = 8, seed = 7L)) =
        FractureGenerator.generate(crate, materials, settings, "Crate") as FractureGenerator.Result.Generated

    @Test
    fun Generate_NamesEachPieceAndWritesItAsAnObjObject() {
        val result = generate()
        val pieces = result.data.pieces

        assertTrue(pieces.size >= 2, "${pieces.size}")
        assertEquals(pieces.indices.map { "Crate_piece_$it" }, pieces.map { it.meshPart })
        val objects = result.obj.lines().filter { it.startsWith("o ") }.map { it.removePrefix("o ") }
        assertEquals(pieces.map { it.meshPart }, objects)
        assertTrue(result.obj.lines().any { it == "usemtl Wood" } && result.obj.lines().any { it == "usemtl Metal" })
        pieces.forEach { assertTrue(it.hull.size in 4..FracturePiece.MAX_HULL_POINTS && it.volume > 0f && !it.anchored, it.meshPart) }
        assertEquals(1f, result.data.totalVolume + result.dustShare, 0.02f, "the pieces fill the 1 m³ crate")
        assertEquals("", result.data.model, "filled in by the editor once the OBJ has its GUID")
    }

    @Test
    fun Generate_SameSettingsSameCut_AnotherSeedAnotherCut() {
        assertEquals(generate().obj, generate().obj)
        assertTrue(generate().obj != generate(FractureGenerator.Settings(pieces = 8, seed = 8L)).obj)
    }

    @Test
    fun Generate_InteriorMaterialAndBase() {
        val result = generate(FractureGenerator.Settings(pieces = 8, seed = 7L, interiorMaterial = "Stone", keepBase = true))

        assertEquals("Stone", result.data.interiorMaterial)
        assertTrue(result.obj.lines().any { it == "usemtl Stone" }, "the cut faces use the new material")
        val base = result.data.pieces.single { it.anchored }
        assertEquals(-0.5f, base.hull.minOf { it.y }, 1e-3f, "the base sits on the crate's bottom")
    }

    @Test
    fun Generate_ImpactPointMakesSmallerPiecesThere() {
        val corner = Vector3f(0.45f, 0.45f, 0.45f)
        val result = generate(FractureGenerator.Settings(pieces = 16, seed = 3L, impact = corner))
        val near = result.data.pieces.minBy { it.center.distance(corner) }
        val far = result.data.pieces.maxBy { it.center.distance(corner) }
        assertTrue(near.volume < far.volume, "${near.volume} near the impact, ${far.volume} far")
    }

    @Test
    fun Generate_RejectsAnOpenMesh() {
        val open = FractureMesh(crate.positions, crate.normals, crate.uvs, crate.indices.copyOf(crate.indices.size - 3), crate.materials.copyOf(crate.materials.size - 1))
        val result = FractureGenerator.generate(open, materials, FractureGenerator.Settings(), "Crate")
        assertEquals(RuntimeFracture.Rejection.NOT_WATERTIGHT, (result as FractureGenerator.Result.Rejected).reason)
    }
}
