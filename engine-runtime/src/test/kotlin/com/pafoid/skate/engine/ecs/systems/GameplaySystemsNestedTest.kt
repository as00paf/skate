package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.skate.player.SkateComboComponent
import com.pafoid.skate.engine.gameplay.skate.player.SkateSurfaceAudioSystem
import com.pafoid.skate.engine.gameplay.skate.player.SkateSurfaceParticlesSystem
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.reflect.KClass

class GameplaySystemsNestedTest {

    private val dt = 1f / 60f
    private val scene = Scene("test").apply { isRunning = true }
    private val group = GameObject("Area")
        .addComponent(Transform(Vector3f(50f, 0f, 20f), rotation = Vector3f(0f, 90f, 0f)))

    init {
        scene.addChild(group)
    }

    private fun nested(vararg components: Component): GameObject {
        val go = GameObject("Player").addComponent(Transform())
        @Suppress("UNCHECKED_CAST")
        components.forEach { go.addComponent(it::class as KClass<Component>, it) }
        group.addChild(go)
        return go
    }

    private fun body(at: Vector3f = Vector3f()) = RigidBody3D(80f).apply { rawBody = FakeBodyHandle(at, 0f, mass = 1f) }

    private fun matches(system: System, go: GameObject): Boolean {
        system.init(scene)
        return system.matchedEntities() == 1 && go.parent === group
    }

    @Test
    fun CharacterMotionSystem_ActsOnAnObjectNestedOneGroupDeepAndMoved() {
        val go = nested(MotionIntent(), GroundStateComponent(), body())
        assertTrue(matches(CharacterMotionSystem(), go))
    }

    @Test
    fun LocomotionSystem_ActsOnAnObjectNestedOneGroupDeepAndMoved() {
        val go = nested(
            PlayerController(), LocomotionComponent(), GroundStateComponent(), InputStateComponent(), body(),
        )
        assertTrue(matches(LocomotionSystem(mockk(relaxed = true)), go))
    }

    @Test
    fun TraversalSystem_ActsOnAnObjectNestedOneGroupDeepAndMoved() {
        val go = nested(TraversalComponent(), PlayerController(), InputStateComponent(), GroundStateComponent(), body())
        assertTrue(matches(TraversalSystem(mockk(relaxed = true), null, mockk(relaxed = true)), go))
    }

    @Test
    fun SwimSystem_ActsOnAnObjectNestedOneGroupDeepAndMoved() {
        val go = nested(SwimComponent(), PlayerController(), InputStateComponent(), GroundStateComponent(), body())
        assertTrue(matches(SwimSystem(null, null, { null }), go))
    }

    @Test
    fun SkateSystems_ActOnAnObjectNestedOneGroupDeepAndMoved() {
        val go = nested(
            PlayerController(), SkateStateComponent(), SkateComboComponent(), SkateTrickInputComponent(),
            InputStateComponent(), GroundStateComponent(), body(),
        )
        assertTrue(matches(SkateIntentSystem(mockk(relaxed = true)), go))
        assertTrue(matches(SkateStateSystem(mockk(relaxed = true)), go))
        assertTrue(matches(SkateSurfaceSystem(mockk(relaxed = true), mockk(relaxed = true)), go))
        assertTrue(matches(SkateSurfaceAudioSystem(mockk(relaxed = true), mockk<EventSystem>(relaxed = true)), go))
        assertTrue(matches(SkateSurfaceParticlesSystem(mockk(relaxed = true), { mockk(relaxed = true) }), go))
    }

    @Test
    fun SkateBailCraterSystem_ActsOnAnObjectNestedOneGroupDeepAndMoved() {
        val go = nested(SkateStateComponent(), TrailWriterComponent(), body())
        assertTrue(matches(SkateBailCraterSystem(), go))
    }

    @Test
    fun TrailStampSystem_ActsOnAnObjectNestedOneGroupDeepAndMoved() {
        val go = nested(TrailWriterComponent())
        assertTrue(matches(TrailStampSystem(mockk(relaxed = true), mockk(relaxed = true)), go))
    }

    @Test
    fun MountFollowSystem_PlacesTheBoardInWorldSpaceUnderANestedRider() {
        val offset = Vector3f(0.05f, -0.05f, 0.1f)
        val ridden = MountRiderComponent(mountTargetName = "Board", mountOffset = Vector3f(offset))
            .apply { mounted = true }
        val rider = nested(ridden)
        val board = GameObject("Board").addComponent(Transform())
        scene.addChild(board)
        val system = MountFollowSystem().also { it.init(scene) }

        system.update(dt)

        val feet = rider.worldPosition
        val expected = MountMath.mountPosition(feet, MotionMath.yawOfRotation(rider.worldRotation), offset)
        assertEquals(1, system.matchedEntities())
        assertEquals(expected.x, board.worldPosition.x, 1e-4f)
        assertEquals(expected.y, board.worldPosition.y, 1e-4f)
        assertEquals(expected.z, board.worldPosition.z, 1e-4f)
        val yaw = MotionMath.yawOfRotation(rider.worldRotation)
        assertEquals(yaw, MotionMath.yawOfRotation(board.worldRotation), 1e-3f)
    }

    @Test
    fun MountSystem_SnapsANestedRiderOntoTheMountByName() {
        val handle = FakeBodyHandle(Vector3f(), 0f, mass = 1f)
        val boardHandle = FakeBodyHandle(Vector3f(0.5f, 0.06f, 0.8f), 0.7f, mass = 1f)
        val offset = Vector3f(0.05f, -0.05f, 0.1f)
        val rider = nested(
            RigidBody3D(80f).apply { rawBody = handle },
            MountRiderComponent(mountTargetName = "Board", mountOffset = Vector3f(offset)).apply { mounted = true },
            MotionIntent().apply { mount = MountRequest.MOUNT },
        )
        val boardGroup = GameObject("Boards").addComponent(Transform())
        scene.addChild(boardGroup)
        val board = GameObject("Board").addComponent(Transform())
            .addComponent(RigidBody3D(2f).apply { rawBody = boardHandle })
        boardGroup.addChild(board)
        val system = MountSystem().also { it.init(scene) }

        system.update(dt)

        val feet = MountMath.riderFeet(Vector3f(0.5f, 0.06f, 0.8f), 0.7f, offset)
        assertEquals(feet.x, handle.location.x, 1e-5f)
        assertEquals(feet.z, handle.location.z, 1e-5f)
        assertEquals(MountRequest.NONE, rider.requireComponent<MotionIntent>().mount)
    }

    @Test
    fun RespawnSystem_RespawnsANestedPlayerAtAMovedSpawnPointInWorldSpace() {
        val handle = FakeBodyHandle(Vector3f(0f, 1f, 0f), 0f, mass = 1f)
        val controller = PlayerController(waterResponse = WaterResponse.BAIL, respawnDelay = 0.5f)
        val player = nested(RigidBody3D(80f).apply { rawBody = handle }, controller)
        val spawnGroup = GameObject("Spawns").addComponent(Transform(Vector3f(-10f, 0f, 4f)))
        scene.addChild(spawnGroup)
        val spawn = GameObject("Spawn").apply {
            tag = PrefabsGenerator.SPAWN_POINT_TAG
            addComponent(Transform(Vector3f(1f, 2f, 3f)))
        }
        spawnGroup.addChild(spawn)
        val system = RespawnSystem().also { it.init(scene) }

        system.update(dt)
        handle.location.set(20f, -0.5f, 0f)
        system.onWaterEntered(WaterEntered(GameObject("Pool"), player))
        repeat(40) { system.update(dt) }

        assertEquals(1, system.matchedEntities())
        assertEquals(-9f, handle.location.x, 1e-4f)
        assertEquals(2f, handle.location.y, 1e-4f)
        assertEquals(7f, handle.location.z, 1e-4f)
    }
}
