package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.physics3d.fracture.FractureMesh
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFractureReference
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-29o: piece counts, seeds, impact cells, the base anchor and per-material split of runtime breaks. */
class RuntimeBreakMathTest {

    @Test
    fun PieceCounts_GrowWithOverkill_WithinTheirBounds() {
        assertEquals(4, RuntimeBreakMath.pieceCount(0f, 100f, 12))
        assertEquals(8, RuntimeBreakMath.pieceCount(50f, 100f, 12))
        assertEquals(12, RuntimeBreakMath.pieceCount(1000f, 100f, 12))
        assertEquals(4, RuntimeBreakMath.pieceCount(Float.NaN, 100f, 12))
        assertEquals(2, RuntimeBreakMath.refractureCount(0f, 10f))
        assertEquals(4, RuntimeBreakMath.refractureCount(5f, 10f))
        assertEquals(6, RuntimeBreakMath.refractureCount(100f, 10f))
    }

    @Test
    fun ImpactPoint_SnapsToTheCentreOfItsFiveCentimetreCell() {
        val p = RuntimeBreakMath.quantize(Vector3f(0.01f, 0.049f, -0.01f))

        assertEquals(0.025f, p.x, 1e-6f)
        assertEquals(0.025f, p.y, 1e-6f)
        assertEquals(-0.025f, p.z, 1e-6f)
        assertEquals(p, RuntimeBreakMath.quantize(Vector3f(0.02f, 0.03f, -0.04f)), "nearby hits share a cell")
    }

    @Test
    fun Seeds_CarryThePieceCount_AndRefractureSeedsReplay() {
        val packed = RuntimeBreakMath.packSeed(0x1234_5678_9ABC_DEF0L, 12)

        assertEquals(12, RuntimeBreakMath.piecesOf(packed))
        assertNotEquals(0L, RuntimeBreakMath.packSeed(0L, 4))
        assertEquals(RuntimeBreakMath.refractureSeed(7L, 2, 0), RuntimeBreakMath.refractureSeed(7L, 2, 0))
        assertNotEquals(RuntimeBreakMath.refractureSeed(7L, 2, 0), RuntimeBreakMath.refractureSeed(7L, 3, 0))
        assertEquals("destruction/abc/0", RuntimeBreakMath.seedStream("abc", 0))
    }

    @Test
    fun Anchor_OnTheSupportSide_FarFromTheHit_RaisedIntoTheProp() {
        // A 2 m cube centred on the origin, hit on its +X side, standing on the floor (support down)
        val cube = centred(RuntimeFractureReference.voxels(setOf(Triple(0, 0, 0)), size = 2f))

        val anchor = RuntimeBreakMath.anchor(cube.positions, Vector3f(1f, 0f, 0f), Vector3f(0f, -1f, 0f))!!

        assertEquals(-1f, anchor.x, 1e-5f, "the bottom corner away from the hit")
        assertEquals(-1f + 0.4f, anchor.y, 1e-5f, "raised by 20 % of the 2 m extent")
    }

    @Test
    fun SplitBySlot_OneMeshPerMaterial_WithOnlyItsVertices() {
        val two = RuntimeFractureReference.voxels(setOf(Triple(0, 0, 0)), size = 1f)
        val materials = IntArray(two.triangleCount) { if (it < 2) 3 else 0 }
        val mesh = FractureMesh(two.positions, two.normals, two.uvs, two.indices, materials)

        val split = RuntimeBreakMath.splitBySlot(mesh)

        assertEquals(listOf(0, 3), split.map { it.first })
        assertEquals(2, split[1].second.triangleCount)
        assertEquals(10, split[0].second.triangleCount)
        assertTrue(split[1].second.vertexCount <= 6)
        split.forEach { (_, m) -> assertTrue(m.indices.all { it < m.vertexCount }) }
    }

    @Test
    fun Keys_EqualForTheSameCut_DifferentOtherwise() {
        val a = RuntimeFractureKey.of("model:crate", 5L, Vector3f(0.025f, 0f, 0f), 6, Vector3f(0f, -1f, 0f))
        val b = RuntimeFractureKey.of("model:crate", 5L, Vector3f(0.025f, 0f, 0f), 6, Vector3f(0f, -1f, 0f))

        assertEquals(a, b)
        assertNotEquals(a, RuntimeFractureKey.of("model:crate", 6L, Vector3f(0.025f, 0f, 0f), 6, Vector3f(0f, -1f, 0f)))
        assertNotEquals(a, RuntimeFractureKey.of("model:crate", 5L, Vector3f(0.025f, 0f, 0f), 6, null))
    }

    companion object {
        /** [mesh] moved so its bounds are centred on the origin. */
        fun centred(mesh: FractureMesh): FractureMesh {
            val p = mesh.positions.copyOf()
            val min = FloatArray(3) { Float.MAX_VALUE }
            val max = FloatArray(3) { -Float.MAX_VALUE }
            for (i in 0 until p.size / 3) for (k in 0 until 3) { min[k] = minOf(min[k], p[i * 3 + k]); max[k] = maxOf(max[k], p[i * 3 + k]) }
            for (i in 0 until p.size / 3) for (k in 0 until 3) p[i * 3 + k] -= (min[k] + max[k]) / 2f
            return FractureMesh(p, mesh.normals, mesh.uvs, mesh.indices, mesh.materials)
        }
    }
}
