package com.pafoid.skate.engine.environment

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterPreset
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WaterQueriesTest {
    private val queries = WaterQueries()

    private fun water(at: Vector3f, yawDeg: Float = 0f, configure: WaterComponent.() -> Unit = {}) = GameObject("Water").apply {
        addComponent(Transform(Vector3f(at)).also {
            it.worldMatrix.translation(at).rotateY(Math.toRadians(yawDeg.toDouble()).toFloat())
        })
        addComponent(WaterComponent(sizeX = 10f, sizeZ = 4f, depth = 2f, waves = mutableListOf()).apply(configure))
    }

    @Test
    fun sample_ReportsSurfaceFlowDensityAndFloor_InsideTheYawedRectangle() {
        // Turned 90°: the 10 m side runs along world Z, local +X flow becomes world −Z
        val pool = water(Vector3f(5f, 1f, 0f), yawDeg = 90f) { flowVelocity.set(2f, 0f); density = 1025f; linearDrag = 0.7f }
        queries.refresh(listOf(pool), null)

        val out = WaterSample()
        assertTrue(queries.sample(5.5f, 4.5f, 0f, out), "inside along the long side")
        assertEquals(1f, out.surfaceY, 1e-5f)
        assertEquals(-1f, out.floorY, 1e-5f)
        assertEquals(0f, out.flow.distance(0f, 0f, -2f), 1e-5f)
        assertEquals(1025f, out.density)
        assertEquals(0.7f, out.linearDrag)
        assertSame(pool, out.source)
        assertFalse(queries.sample(9f, 0f, 0f, out), "outside the short side after the yaw")
    }

    @Test
    fun surface_FollowsTheSameWavesAsTheRenderer() {
        val env = EnvironmentComponent().apply { windSpeed = 6f; windDirection = 40f }
        val pool = water(Vector3f(0f, 2f, 0f)) { waves.addAll(WaterPreset.LAKE.waves()); windDrivenWaves = true }
        queries.refresh(listOf(pool), env)

        val reference = WaterWaves().configure(WaterPreset.LAKE.waves(), true, 6f, 40f)
        val out = WaterSample()
        queries.sample(1.3f, -0.7f, 3.2f, out)
        assertEquals(2f + reference.heightAt(1.3f, -0.7f, 3.2f), out.surfaceY, 1e-5f)
    }

    @Test
    fun volumeAt_CoversFloorToHighestCrest() {
        val pool = water(Vector3f()) { waves.add(GerstnerWave(amplitude = 0.3f, wavelength = 10f)) }
        queries.refresh(listOf(pool), null)
        assertSame(pool, queries.volumeAt(0f, -1.9f, 0f)?.source)
        assertSame(pool, queries.volumeAt(0f, 0.29f, 0f)?.source)
        assertNull(queries.volumeAt(0f, 0.4f, 0f))
        assertNull(queries.volumeAt(0f, -2.1f, 0f))
    }

    @Test
    fun submersion_GivesFeetCentreAndHeadDepths() {
        queries.refresh(listOf(water(Vector3f())), null)
        val out = Submersion()
        // Capsule radius 0.3, height 1.2: 1.8 m tall, centre 0.5 m under
        assertTrue(queries.submersion(Vector3f(0f, -0.5f, 0f), 0.3f, 1.2f, 0f, out))
        assertEquals(1.4f, out.feetDepth, 1e-5f)
        assertEquals(0.5f, out.centerDepth, 1e-5f)
        assertEquals(-0.4f, out.headDepth, 1e-5f)
        assertEquals(1.4f / 1.8f, out.fraction, 1e-5f)
        assertFalse(queries.submersion(Vector3f(20f, 0f, 0f), 0.3f, 1.2f, 0f, out))
    }

    @Test
    fun disabledWater_IsIgnored() {
        val pool = water(Vector3f())
        pool.getComponent<WaterComponent>()!!.enabled = false
        queries.refresh(listOf(pool), null)
        assertTrue(queries.volumes.isEmpty())
    }
    /** Sea west of x = 4 (floor 10 m down), land (5 m up) east of it. */
    private fun oceanScene(): Pair<GameObject, GameObject> {
        val ocean = GameObject("Ocean").apply { addComponent(OceanComponent(seaLevel = 1f, waves = mutableListOf())) }
        ocean.getComponent<OceanComponent>()!!.runtime.useMask(
            OceanMask.build(-40f, -40f, 8f, 11, 1f) { i, _ -> if (i >= 6) 6f else -9f },
        )
        return GameObject("Root").apply { addChild(ocean) } to ocean
    }

    @Test
    fun ocean_IsWaterOverTheSea_WithItsFloorAndSettings_AndNoneOnLand() {
        val (root, ocean) = oceanScene()
        queries.refresh(emptyList(), null, root)

        val out = WaterSample()
        assertTrue(queries.sample(-24f, 0f, 0f, out), "open sea")
        assertEquals(1f, out.surfaceY, 1e-5f)
        assertEquals(-9f, out.floorY, 1e-4f)
        assertEquals(1025f, out.density)
        assertSame(ocean, out.source)
        assertSame(ocean, queries.volumeAt(-24f, -5f, 0f)?.source)
        assertNull(queries.volumeAt(-24f, -9.5f, 0f), "below the sea floor")
        assertFalse(queries.sample(24f, 0f, 0f, out), "land")
        assertSame(ocean, queries.ocean?.source)
        assertTrue(queries.sample(-200f, 0f, 0f, out), "off the mask: open sea")
        assertEquals(1f - WaterQueries.OPEN_SEA_DEPTH, out.floorY)
    }

    @Test
    fun ocean_IsCutOut_InsideABoundedWaterThatCutsIt() {
        val (root, _) = oceanScene()
        val pool = water(Vector3f(-24f, -30f, 0f)) { cutsOcean = true }
        queries.refresh(listOf(pool), null, root)
        val out = WaterSample()
        assertTrue(queries.sample(-24f, 0f, 0f, out))
        assertSame(pool, out.source, "the bounded water alone counts in its rectangle")
        assertNull(queries.volumeAt(-24f, 0f, 0f), "at sea level, above the pool: no water")

        pool.getComponent<WaterComponent>()!!.cutsOcean = false
        queries.refresh(listOf(pool), null, root)
        assertSame(root.children.single { it.name == "Ocean" }, queries.volumeAt(-24f, 0f, 0f)?.source, "not cut: the ocean is there")
    }

    @Test
    fun ocean_WithoutATerrainOrMask_IsEverywhere_AndGoesWithItsComponent() {
        val ocean = GameObject("Ocean").apply { addComponent(OceanComponent(seaLevel = -2f, waves = mutableListOf())) }
        val root = GameObject("Root").apply { addChild(ocean) }
        queries.refresh(emptyList(), null, root, awaitMask = true)
        val out = WaterSample()
        assertTrue(queries.sample(500f, -300f, 0f, out))
        assertEquals(-2f, out.surfaceY, 1e-5f)

        ocean.getComponent<OceanComponent>()!!.enabled = false
        queries.refresh(emptyList(), null, root)
        assertTrue(queries.volumes.isEmpty())
        assertNull(queries.ocean)
    }

    @Test
    fun refresh_DoesNotWalkTheSceneEachStep_AndReResolvesTheOceanAfterRemovalAndAdd() {
        val ocean = GameObject("Ocean").apply { addComponent(OceanComponent(seaLevel = -2f, waves = mutableListOf())) }
        val root = GameObject("Root").apply { addChild(ocean) }
        repeat(50) { queries.refresh(emptyList(), null, root) }
        assertSame(ocean, queries.ocean?.source)
        assertEquals(1, queries.sceneLookup.walks, "the ocean and terrain are cached between fixed steps")

        root.removeChild(ocean)
        queries.refresh(emptyList(), null, root)
        assertNull(queries.ocean, "removed")

        val next = GameObject("Ocean 2").apply { addComponent(OceanComponent(seaLevel = 3f, waves = mutableListOf())) }
        root.addChild(next)
        repeat(50) { queries.refresh(emptyList(), null, root) }
        assertSame(next, queries.ocean?.source, "added")
        assertEquals(3f, queries.ocean!!.seaLevel, 1e-5f)
        assertEquals(3, queries.sceneLookup.walks)
    }
}
