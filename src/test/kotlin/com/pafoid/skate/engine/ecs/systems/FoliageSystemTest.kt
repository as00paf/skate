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
