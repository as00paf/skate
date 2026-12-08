package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.render.instancing.InstancePacking
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** REN-38 (REN-29 task 4): foliage types, the grass clump, LOD selection and deterministic placement. */
class FoliagePlacementTest {

    private fun spec(
        layers: List<FoliageLayer> = listOf(FoliageLayer(densityPer100m2 = 100f, minSpacing = 1f)),
        sizeX: Float = 40f, sizeZ: Float = 24f, origin: Vector3f = Vector3f(5f, 2f, -3f), yaw: Float = 0f,
        seedOffset: Int = 0, maxSlope: Float = 90f,
    ) = FoliagePlacer.Spec(sizeX, sizeZ, origin, yaw, layers, projectSeed = 42L, seedName = "foliage/Patch", seedOffset = seedOffset, maxSlope = maxSlope)

    private fun records(cells: List<FoliageCell>, layer: Int = 0): List<List<Float>> =
        cells.flatMap { c -> val l = c.layers[layer]; (0 until l.count).map { i -> l.data.copyOfRange(i * 16, i * 16 + 16).toList() } }

    @Test
    fun FoliageType_RoundTripsAsJson_WithDefaults() {
        val tree = FoliageType(
            kind = FoliageKind.MESH, lods = listOf(FoliageLod("models/tree.glb", 0.3f), FoliageLod("models/tree_lod1.glb", 0.1f), FoliageLod("", 0f)),
            wind = FoliageWind(FoliageWindProfile.TREE, stiffness = 0.6f),
        )
        val back = FoliageType.fromJson(tree.toJson())
        assertEquals(tree, back)
        assertEquals(2, back.effectiveLods().size, "LODs without a model are skipped")
        assertTrue(back.casts, "meshes cast by default")
        assertFalse(FoliageType.DEFAULT_GRASS.casts, "grass doesn't")
        assertEquals(FoliageType(), FoliageType.fromJson("{}"))
        assertThrows(IllegalArgumentException::class.java) { FoliageType.fromJson("""{"version": 99}""") }
    }

    @Test
    fun GrassClump_HasTaperedBlades_HeightInAlpha_AndUpwardNormals() {
        val params = GrassParams(blades = 9, height = 0.6f)
        val m = GrassMeshBuilder.build(params)
        assertEquals(9 * GrassMeshBuilder.VERTICES_PER_BLADE, m.vertexCount)
        assertEquals(9 * GrassMeshBuilder.TRIANGLES_PER_BLADE * 3, m.indices.size)
        assertTrue(m.indices.all { it in 0 until m.vertexCount })
        assertEquals(m.vertexCount * 4, m.colors.size)
        assertEquals(m.vertexCount * 3, m.tangents.size)
        for (v in 0 until m.vertexCount) {
            val y = m.positions[v * 3 + 1]
            val a = m.colors[v * 4 + 3]
            assertTrue(y >= 0f && y <= GrassMeshBuilder.maxHeight(params) + 1e-5f)
            assertTrue(a in 0f..1f + 1e-5f, "wind height in alpha: $a")
            if (y == 0f) assertEquals(0f, a, "roots don't sway")
            val nx = m.normals[v * 3]; val ny = m.normals[v * 3 + 1]; val nz = m.normals[v * 3 + 2]
            assertEquals(1f, sqrt(nx * nx + ny * ny + nz * nz), 1e-4f)
            assertTrue(ny > 0.8f, "normals lean up")
        }
        // Same parameters, same mesh (cached by parameters on the GPU side)
        assertArrayEquals(m.positions, GrassMeshBuilder.build(params).positions)
        assertEquals(GrassMeshBuilder.MAX_BLADES * 5, GrassMeshBuilder.build(GrassParams(blades = 10_000)).vertexCount)
    }

    @Test
    fun Lod_PicksByScreenSize_WithHysteresis_AndCullsBelowTheCullSize() {
        val min = floatArrayOf(0.3f, 0.1f, 0.05f)
        fun select(screen: Float, current: Int) = VegetationLod.select(screen, min, 3, 0.01f, current)
        assertEquals(0, select(0.5f, VegetationLod.CULLED))
        assertEquals(1, select(0.2f, VegetationLod.CULLED))
        assertEquals(2, select(0.02f, VegetationLod.CULLED), "the last LOD is kept down to the cull size")
        assertEquals(VegetationLod.CULLED, select(0.005f, 2))
        // Just below the LOD 0 threshold: stays at 0 (10 % hysteresis), but a fresh instance takes LOD 1
        assertEquals(0, select(0.28f, 0))
        assertEquals(1, select(0.28f, 1))
        assertEquals(1, select(0.31f, 1), "going finer needs 10 % above the threshold")
        assertEquals(0, select(0.34f, 1))
        assertEquals(VegetationLod.CULLED, VegetationLod.select(1f, min, 0, 0.01f, 0))
        // A 1 m sphere 10 m away with a 90° lens covers a tenth of the screen
        assertEquals(0.1f, VegetationLod.screenSize(1f, 10f, (Math.PI / 2).toFloat()), 1e-5f)
    }

    @Test
    fun Placement_IsDeterministic_PerCell_AndIndependentOfOtherLayersAndCells() {
        val s = spec()
        val probe = FlatSurfaceProbe(2f)
        val all = FoliagePlacer.placeAll(s, probe)
        assertEquals(records(all), records(FoliagePlacer.placeAll(s, probe)), "same inputs, same plants")
        assertEquals(6, FoliagePlacer.cells(s).size, "40 × 24 m in 16 m cells")

        // A cell placed alone equals the same cell placed with all the others
        val alone = FoliagePlacer.placeCell(s, 1, 1, probe)
        assertEquals(records(all.filter { it.cx == 1 && it.cz == 1 }), records(listOf(alone)))

        // Adding a layer doesn't move the first one
        val two = spec(layers = s.layers + FoliageLayer(foliageType = "foliage/bush.skfoliage", densityPer100m2 = 5f, minSpacing = 3f))
        val withBush = FoliagePlacer.placeAll(two, probe)
        assertEquals(records(all), records(withBush, 0))
        assertTrue(records(withBush, 1).isNotEmpty())

        // Reroll: another seed offset, other plants
        assertNotEquals(records(all), records(FoliagePlacer.placeAll(spec(seedOffset = 1), probe)))
    }

    @Test
    fun Placement_FillsTheTurnedRectangle_AtTheLayerDensity_OnTheSurface() {
        val yaw = 0.6f
        val origin = Vector3f(5f, 2f, -3f)
        val layer = FoliageLayer(densityPer100m2 = 100f, minSpacing = 1f, scaleMin = 0.5f, scaleMax = 1.5f)
        val cells = FoliagePlacer.placeAll(spec(listOf(layer), yaw = yaw, origin = origin), FlatSurfaceProbe(2f))
        val count = cells.sumOf { it.instanceCount }
        // 960 m² at 1 per m² (one plant per 1 m grid point, every point kept)
        assertTrue(count in 900..960, "count $count")
        val m = Matrix4f()
        for (c in cells) {
            val l = c.layers[0]
            for (i in 0 until l.count) {
                assertEquals(2f, l.y(i), 1e-5f, "on the plane")
                // Back into the patch frame: inside the rectangle
                val dx = l.x(i) - origin.x; val dz = l.z(i) - origin.z
                val lx = dx * cos(yaw) - dz * sin(yaw); val lz = dx * sin(yaw) + dz * cos(yaw)
                assertTrue(abs(lx) <= 20f + 1e-3f && abs(lz) <= 12f + 1e-3f, "($lx, $lz)")
                assertTrue(l.scales[i] in 0.5f..1.5f)
                InstancePacking.matrix(l.data, i, m)
                assertEquals(l.scales[i], m.getScale(Vector3f()).y, 1e-4f)
                assertTrue(l.random(i) in 0f..1f)
                val tint = l.data[i * 16 + 12]
                assertTrue(tint in -1f..1f)
                assertEquals(1f, l.data[i * 16 + 15], "LOD fade starts at 1")
                assertTrue(c.minX <= l.x(i) && l.x(i) <= c.maxX)
            }
        }
    }

    @Test
    fun Placement_RejectsSteepSurfaces_AndPlantsEveryLevelWithAllHits() {
        val layer = FoliageLayer(densityPer100m2 = 100f, minSpacing = 2f)
        // A probe with a 60° slope west of x = 0 and two floors (0 m and 3 m) east of it
        val probe = SurfaceProbe { x, _, _, _, _, mode, out ->
            out.clear()
            if (x < 0f) out.add(0f, 0.866f, 0.5f, 0f)
            else { out.add(3f, 0f, 1f, 0f); if (mode == SurfaceHitMode.ALL) out.add(0f, 0f, 1f, 0f) }
        }
        val s = FoliagePlacer.Spec(32f, 16f, Vector3f(), 0f, listOf(layer), 1L, "f", maxSlope = 45f, top = 10f, bottom = -10f)
        val top = FoliagePlacer.placeAll(s, probe).flatMap { c -> (0 until c.layers[0].count).map { c.layers[0].x(it) to c.layers[0].y(it) } }
        assertTrue(top.isNotEmpty())
        assertTrue(top.all { it.first >= 0f && it.second == 3f }, "nothing on the slope, the top floor only")
        val all = FoliagePlacer.Spec(32f, 16f, Vector3f(), 0f, listOf(layer), 1L, "f", maxSlope = 45f, top = 10f, bottom = -10f, mode = SurfaceHitMode.ALL)
        val both = FoliagePlacer.placeAll(all, probe).flatMap { c -> (0 until c.layers[0].count).map { c.layers[0].y(it) } }
        assertEquals(top.size * 2, both.size, "a plant on each floor")
    }

    @Test
    fun densityMask_ThinsProportionally_WithoutShiftingThePlants() {
        val layer = com.pafoid.skate.engine.ecs.components.FoliageLayer(densityPer100m2 = 100f, minSpacing = 0.5f)
        fun place(mask: com.pafoid.skate.engine.assets.foliage.DensityMask?) = FoliagePlacer.placeAll(
            FoliagePlacer.Spec(32f, 32f, org.joml.Vector3f(), 0f, listOf(layer), 3L, "m", masks = listOf(mask)), FlatSurfaceProbe(0f),
        ).flatMap { c -> (0 until c.layers[0].count).map { c.layers[0].x(it) to c.layers[0].z(it) } }
        val all = place(null)
        val half = place(com.pafoid.skate.engine.assets.foliage.DensityMask(1, 1).also { it[0, 0] = 0.5f })
        val none = place(com.pafoid.skate.engine.assets.foliage.DensityMask(1, 1).also { it[0, 0] = 0f })
        org.junit.jupiter.api.Assertions.assertTrue(none.isEmpty())
        org.junit.jupiter.api.Assertions.assertEquals(0.5, half.size.toDouble() / all.size, 0.06, "${half.size} of ${all.size}")
        org.junit.jupiter.api.Assertions.assertTrue(all.toSet().containsAll(half), "a mask only removes plants")
    }
}
