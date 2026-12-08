package com.pafoid.skate.game.prefabs

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-72 (GPL-29 g6): the skater swims by default, and MainScene has a basin to swim in and climb out of. */
class SkaterSwimDefaultsTest {

    private val prefabs = PrefabsGenerator(mockk(relaxed = true), loadAssets = false)

    @Test
    fun TheSkater_SwimsByDefault_SizedToItsBody_AndOnlyClimbsOut() {
        val skater = prefabs.spawnSkater()
        assertEquals(WaterResponse.SWIM, skater.getComponent<PlayerController>()!!.waterResponse)
        val swim = skater.getComponent<SwimComponent>()!!
        assertEquals(1.82f, swim.bodyHeight, 1e-4f, "the James model's height")
        assertEquals(0.25f, swim.bodyRadius, 1e-4f)
        val traversal = skater.getComponent<TraversalComponent>()!!
        assertTrue(traversal.climbOut)
        assertFalse(traversal.vault || traversal.autoVault || traversal.ledge || traversal.stepUp || traversal.wallRun || traversal.climb,
            "no parkour on foot")
    }

    @Test
    fun TheSkater_CarriesTheSwimClips_AndTheClimbUpClip() {
        listOf("swim_tread", "swim_surface", "swim_under", "swim_under_idle", "swim_dive_in", "parkour_climb_up").forEach { clip ->
            assertTrue(Skater.DEFAULT_ANIMATIONS.any { it.endsWith("/$clip.skanim") }, "$clip in ${Skater.DEFAULT_ANIMATIONS}")
        }
        Skater.SWIM_ANIMATIONS.forEach { path ->
            assertTrue(java.io.File(path.replace("engine:", "assets/")).isFile, "$path is a bundled file")
        }
    }

    @Test
    fun MainScene_HasADeepBasin_OffTheFloor_WithAClimbableCoping() {
        val scene = Scene("MainScene").apply { prefabs.spawnDefaultsSync().forEach { addChild(it) } }
        TransformSystem().also { it.init(scene) }.update(0f)
        val water = scene.findFirstByName(PrefabsGenerator.SWIM_BASIN)!!
        val pool = water.getComponent<WaterComponent>()!!
        val surface = water.getComponent<Transform>()!!.translation.y
        assertEquals(PrefabsGenerator.BASIN_SURFACE_Y, surface)
        assertTrue(pool.depth >= 3f, "deep enough to dive: ${pool.depth}")
        val skater = Skater.swimComponent()
        assertTrue(pool.depth >= skater.diveInMinDepth && pool.depth > skater.bodyHeight, "the skater swims and dives in")

        // The coping's top is the floor's (y = 0), within the treading skater's climb-out reach.
        val coping = scene.findFirstByName(PrefabsGenerator.BASIN_COPING)!!
        val top = top(coping)
        assertEquals(0f, top, 1e-4f)
        val treadingFeet = surface + skater.surfaceHeadHeight - skater.bodyHeight
        assertTrue(top - treadingFeet in skater.climbOutMinHeight..skater.climbOutMaxHeight, "reach: ${top - treadingFeet}")
        assertEquals(BodyType.Static, coping.getComponent<RigidBody3D>()!!.bodyType)
        assertNotNull(coping.getComponent<BoxCollider3D>())

        // The water starts at the coping, right past the floor's south edge, so riding off the floor lands in it.
        val waterNorth = water.getComponent<Transform>()!!.translation.z + pool.sizeZ / 2f
        assertEquals(PrefabsGenerator.BASIN_NORTH_Z, waterNorth, 1e-4f)
        assertEquals(-PrefabsGenerator.PARK_SIZE / 2f - waterNorth, 0.3f, 1e-4f)
    }

    @Test
    fun TheRamp_RunsFromTheBottomUpToTheCopingTop() {
        val scene = Scene("MainScene").apply { prefabs.spawnSwimBasin().forEach { addChild(it) } }
        TransformSystem().also { it.init(scene) }.update(0f)
        val ramp = scene.findFirstByName(PrefabsGenerator.BASIN_RAMP)!!.getComponent<Transform>()!!.worldMatrix
        // The top face's ends (the unit cube is -1..1): south end on the bottom, north end at the coping's top.
        val south = ramp.transformPosition(Vector3f(0f, 1f, -1f))
        val north = ramp.transformPosition(Vector3f(0f, 1f, 1f))
        val bottom = PrefabsGenerator.BASIN_SURFACE_Y - PrefabsGenerator.BASIN_DEPTH
        assertEquals(bottom, south.y, 0.01f, "south end: $south")
        assertEquals(PrefabsGenerator.BASIN_NORTH_Z - PrefabsGenerator.BASIN_LENGTH, south.z, 0.01f)
        assertEquals(0f, north.y, 0.01f, "north end: $north")
        assertEquals(PrefabsGenerator.BASIN_NORTH_Z, north.z, 0.01f)
        val slope = Math.toDegrees(kotlin.math.atan2(north.y - south.y, north.z - south.z).toDouble())
        assertTrue(slope < 25.0, "walkable: $slope°")
    }

    private fun top(go: com.pafoid.skate.engine.ecs.GameObject): Float =
        go.getComponent<Transform>()!!.worldMatrix.transformPosition(Vector3f(0f, 1f, 0f)).y
}
