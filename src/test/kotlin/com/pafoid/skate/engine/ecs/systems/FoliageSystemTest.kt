package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.FoliagePlacement
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-38 (REN-29 §4.4): foliage patches are placed in edit mode, over a few frames, and replaced when edited. */
class FoliageSystemTest {
    private val scene = Scene()
    private val transforms = TransformSystem()
    private val foliage = FoliageSystem().apply { cellsPerUpdate = 4 }
    private val dt = 1f / 60f

    init {
        for (s in listOf(transforms, foliage)) s.init(scene)
    }

    private fun frame() { transforms.update(dt); foliage.update(dt) }

    private fun patch(size: Float = 64f): Pair<GameObject, FoliageComponent> {
        val component = FoliageComponent(areaSizeX = size, areaSizeZ = size, layers = mutableListOf(FoliageLayer(densityPer100m2 = 50f, minSpacing = 2f)))
        val go = GameObject("Meadow").addComponent(Transform(Vector3f(0f, 1f, 0f))).addComponent(component)
        scene.addChild(go)
        return go to component
    }

    @Test
    fun APatch_IsPlacedOverFrames_ThenKeptUntilItsInputsChange() {
        val (go, patch) = patch() // 64 m: 16 cells, 4 per frame
        frame()
        assertTrue(patch.runtime.cells.isEmpty(), "not complete yet: nothing swapped in")
        repeat(3) { frame() }
        assertEquals(16, patch.runtime.cells.size)
        val placed = patch.runtime.cells
        val version = patch.runtime.version
        assertTrue(placed.all { c -> c.layers[0].count > 0 && (0 until c.layers[0].count).all { c.layers[0].y(it) == 1f } })
        assertEquals("foliage/Meadow", patch.resolvedSeedName())
        assertEquals("", patch.seedName, "the default name is never written")

        frame()
        assertSame(placed, patch.runtime.cells, "unchanged inputs: nothing placed again")
        assertEquals(0, foliage.placedLastUpdate)

        // Moving the patch places it again; the old cells keep drawing until the new set is complete
        go.getComponent<Transform>()!!.translation.set(10f, 1f, 0f)
        frame()
        assertSame(placed, patch.runtime.cells)
        repeat(3) { frame() }
        assertNotSame(placed, patch.runtime.cells)
        assertTrue(patch.runtime.version > version)
        assertTrue(patch.runtime.cells.flatMap { c -> (0 until c.layers[0].count).map { c.layers[0].x(it) } }.all { it >= 10f - 32f })
    }

    @Test
    fun Disabling_ClearsTheCells_AndPlacementsWithoutAProbeYet_PlaceNothing() {
        val (_, patch) = patch(size = 16f)
        frame()
        assertEquals(1, patch.runtime.cells.size)
        patch.enabled = false
        frame()
        assertTrue(patch.runtime.cells.isEmpty())

        patch.enabled = true
        patch.placement = FoliagePlacement.TERRAIN // its probe comes with REN-29 task 6
        frame()
        assertTrue(patch.runtime.cells.isEmpty())
        assertTrue(patch.runtime.key != null, "settled: not retried every frame")
    }
}

/** REN-38 slice 38d (AST-65 sidecars): density masks thin a patch, read from `<scene>.foliage/<guid>/<layer>.png`. */
class FoliageMaskSidecarTest {
    @org.junit.jupiter.api.io.TempDir
    lateinit var project: java.io.File

    @Test
    fun aPaintedMask_ThinsItsLayer_AndRepaintingPlacesAgain() {
        val paths = com.pafoid.skate.engine.assets.project.AssetPaths().apply { projectRoot = project }
        val scene = Scene()
        val transforms = TransformSystem().also { it.init(scene) }
        val foliage = FoliageSystem(assetPaths = { paths }).also { it.init(scene); it.scenePath = "Scenes/meadow.scene" }
        val patch = FoliageComponent(areaSizeX = 16f, areaSizeZ = 16f, layers = mutableListOf(FoliageLayer(densityPer100m2 = 100f, minSpacing = 1f)))
        val go = GameObject("Meadow").addComponent(Transform()).addComponent(patch)
        scene.addChild(go)
        fun frame() { transforms.update(1f / 60f); foliage.update(1f / 60f) }
        fun xs() = patch.runtime.cells.flatMap { c -> (0 until c.layers[0].count).map { c.layers[0].x(it) } }

        frame()
        val full = xs()
        assertTrue(full.size > 100, "no mask: ${full.size}")

        // Left half painted out (texel x 0 is the patch's -X side)
        val mask = com.pafoid.skate.engine.assets.foliage.DensityMask(16, 16)
        for (z in 0 until 16) for (x in 0 until 8) mask[x, z] = 0f
        val file = java.io.File(project, com.pafoid.skate.engine.assets.foliage.FoliageMasks.maskPath("Scenes/meadow.scene", go.guid, 0))
        com.pafoid.skate.engine.assets.foliage.FoliageMasks.write(file, mask)
        foliage.invalidateMasks()
        frame()
        val masked = xs()
        assertTrue(masked.none { it < -0.6f }, "nothing on the painted-out half: ${masked.filter { it < -0.6f }.take(5)}")
        assertTrue(full.filter { it > 0.6f }.toSet() == masked.filter { it > 0.6f }.toSet(), "the other half keeps the same plants")
    }

    @Test
    fun theSidecarStore_KeepsPlacementCachesNextToTheScene() {
        val paths = com.pafoid.skate.engine.assets.project.AssetPaths().apply { projectRoot = project }
        val store = com.pafoid.skate.engine.render.vegetation.FoliageCacheStore.sidecar(paths, "Scenes/meadow.scene")
        store.write("guid-1", byteArrayOf(1, 2, 3))
        assertTrue(java.io.File(project, "Scenes/meadow.scene.foliage/guid-1/placement.bin").isFile)
        assertEquals(listOf<Byte>(1, 2, 3), store.read("guid-1")?.toList())
        // An exported game (no project) reads, never writes
        val game = com.pafoid.skate.engine.render.vegetation.FoliageCacheStore.sidecar(com.pafoid.skate.engine.assets.project.AssetPaths(), "Scenes/other.scene")
        game.write("guid-2", byteArrayOf(4))
        assertTrue(!java.io.File(project, "Scenes/other.scene.foliage").exists())
    }
}
