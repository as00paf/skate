package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** AUD-22: the listener's underwater test, as the underwater view's: bounded water, then the ocean. */
class UnderwaterProbeTest {

    private val root = GameObject("root")
    private val probe = UnderwaterProbe()

    private fun under(x: Float, y: Float, z: Float) = probe.isUnderwater(root, x, y, z, 0f, null)

    /** A still 10 x 10 m pool, 3 m deep, with its surface at y = 2. */
    private fun pool(cutsOcean: Boolean = true) {
        val transform = Transform(Vector3f(0f, 2f, 0f))
        GameObject("Pool")
            .addComponent(transform)
            .addComponent(WaterComponent(sizeX = 10f, sizeZ = 10f, depth = 3f).apply { waves.clear(); this.cutsOcean = cutsOcean })
            .also { root.addChild(it) }
        TransformSystem().updateTransform(transform)
    }

    /** A still sea at y = 0, everywhere. */
    private fun ocean() {
        root.addComponent(OceanComponent(seaLevel = 0f, shoreMask = ShoreMask.NONE).apply { waves.clear() })
    }

    @Test
    fun BoundedWater_UnderBetweenItsSurfaceAndFloor_InsideItsRectangle() {
        pool()
        assertTrue(under(1f, 1f, 1f))
        assertFalse(under(1f, 2.5f, 1f), "above the surface")
        assertFalse(under(1f, -1.5f, 1f), "below the floor")
        assertFalse(under(6f, 1f, 1f), "beside it")
    }

    @Test
    fun Ocean_UnderItsSurface() {
        ocean()
        assertTrue(under(50f, -1f, 30f))
        assertFalse(under(50f, 0.5f, 30f))
    }

    @Test
    fun ABoundedWaterThatCutsTheOcean_HidesItThere() {
        ocean()
        pool(cutsOcean = true)
        assertFalse(under(1f, -2f, 1f), "under the pool's floor, where the ocean is cut")
        assertTrue(under(20f, -2f, 1f), "the sea beside the pool")
    }

    @Test
    fun ABoundedWaterThatDoesNotCutTheOcean_LeavesTheSeaUnderIt() {
        ocean()
        pool(cutsOcean = false)
        assertTrue(under(1f, 1f, 1f), "in the pool, above the sea")
        assertTrue(under(1f, -2f, 1f), "under the pool's floor: the sea, which has no floor for the listener")
        assertFalse(under(1f, 2.5f, 1f), "above both")
    }

    @Test
    fun TheOcean_HasNoFloor_ForTheListener() {
        ocean()
        assertTrue(under(0f, -500f, 0f))
    }

    @Test
    fun NoWater_IsDry() {
        assertFalse(under(0f, -100f, 0f))
    }
}
