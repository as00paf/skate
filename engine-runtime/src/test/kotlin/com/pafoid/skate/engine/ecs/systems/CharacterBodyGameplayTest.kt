package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class CharacterBodyGameplayTest {

    private val worlds = ArrayList<IPhysics3D>()
    private val dt = 1f / 60f

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private class Rig(val manager: SystemManager, val scene: Scene, val walker: GameObject) {
        val body get() = walker.requireComponent<CharacterBody3D>()
        val input get() = walker.requireComponent<InputStateComponent>()
        val ground get() = walker.requireComponent<GroundStateComponent>()
        val locomotion get() = walker.requireComponent<LocomotionComponent>()
        val feet get() = body.getWorldPosition()
        val speed get() = Vector3f(body.linearVelocity.x, 0f, body.linearVelocity.z).length()

        fun run(seconds: Float, dt: Float = 1f / 60f, each: () -> Unit = {}) = repeat((seconds / dt).toInt()) {
            each()
            manager.update(dt)
        }
    }

    private fun rig(backend: PhysicsBackend, floorType: BodyType = BodyType.Static): Rig {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val manager = SystemManager().apply {
            addSystem(physics)
            addSystem(PhysicsFrameSystem(physics))
            addSystem(GroundProbeSystem(physics.groundQueries))
            addSystem(RespawnSystem())
            addSystem(LocomotionSystem(cameras))
            addSystem(CharacterMotionSystem())
            start()
        }
        val walker = GameObject("Walker")
            .addComponent(Transform(Vector3f(0f, 0.05f, 0f)))
            .addComponent(CharacterBody3D())
            .addComponent(InputStateComponent(source = InputSource.NONE))
            .addComponent(PlayerController())
            .addComponent(GroundStateComponent())
            .addComponent(LocomotionComponent())
        val floor = GameObject("Floor")
            .addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
            .addComponent(RigidBody3D(if (floorType == BodyType.Static) 0f else 100f, floorType))
            .addComponent(BoxCollider3D(Vector3f(30f, 0.5f, 30f)))
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(floor)
            addChild(walker)
        }
        manager.loadScene(scene)
        scene.isRunning = true
        return Rig(manager, scene, walker).also { it.run(1f) } // settle on the floor
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun `the walker stands on its character body, and the ground probe skips its own capsule`(backend: PhysicsBackend) {
        val r = rig(backend)
        assertTrue(r.ground.ground.standing, "$backend: standing (${r.ground.ground}, ${r.body.groundState})")
        assertEquals(0f, r.ground.ground.distance, 0.1f, "$backend: the floor under the feet, not the capsule itself")
        assertEquals(0f, r.feet.y, 0.06f, "$backend: on the floor")
        assertEquals(backend == PhysicsBackend.JOLT, CharacterBodies.isNative(r.body), "$backend: Jolt's character is native")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun `walking input reaches the walk speed along the camera's forward`(backend: PhysicsBackend) {
        val r = rig(backend)
        r.input.digitalMove = true
        r.input.moveDirection.set(0f, 1f)
        val start = r.feet
        r.run(2f)
        assertEquals(r.locomotion.walkSpeed, r.speed, 0.35f, "$backend: walk speed")
        assertEquals(LocomotionState.WALK, r.locomotion.state)
        val moved = Vector3f(r.feet).sub(start)
        assertTrue(moved.z < -3f, "$backend: walked toward -Z (camera forward): $moved")
        assertEquals(0f, r.feet.y, 0.08f, "$backend: still on the floor")
        assertTrue(r.ground.ground.standing)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun `the jump leaves the ground and lands again`(backend: PhysicsBackend) {
        val r = rig(backend)
        var top = 0f
        var press = true
        r.run(3f) {
            r.input.jumpPressed = press
            r.input.jumpHeld = true
            press = false
            top = maxOf(top, r.feet.y)
        }
        assertEquals(LocomotionComponent().jumpHeight, top, 0.15f, "$backend: a held jump peaks at the jump height (GPL-80)")
        assertEquals(0f, r.feet.y, 0.08f, "$backend: landed")
        assertTrue(r.ground.ground.standing, "$backend: standing again")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["SIMPLE"], mode = EnumSource.Mode.EXCLUDE)
    fun `on a moving platform the walker idles, walks at its own speed and jumps in place`(backend: PhysicsBackend) {
        val r = rig(backend, BodyType.Kinematic)
        val floor = r.scene.children.first { it.name == "Floor" }.requireComponent<RigidBody3D>()
        floor.linearVelocity = Vector3f(3f, 0f, 0f)
        val place = { Vector3f(r.feet).sub(floor.getWorldPosition()) }
        val stand = place()
        r.run(3f) { assertEquals(LocomotionState.IDLE, r.locomotion.state, "$backend: the ride is not a walk") }
        assertEquals(0f, place().distance(stand), 0.02f, "$backend: idles where it stood")

        var press = true
        var top = 0f
        r.run(2f) {
            r.input.jumpPressed = press
            r.input.jumpHeld = true
            press = false
            top = maxOf(top, r.feet.y)
        }
        assertTrue(top > 0.5f, "$backend: jumped $top m")
        assertEquals(0f, place().distance(stand), 0.06f, "$backend: lands where it left the platform")

        r.input.digitalMove = true
        r.input.moveDirection.set(0f, 1f)
        r.run(2f)
        assertEquals(r.locomotion.walkSpeed, r.speed, 0.35f, "$backend: walks at its own speed on it")
        assertEquals(stand.x, place().x, 0.1f, "$backend: walks straight across it")
    }

    private fun walkSpeedWith(backend: PhysicsBackend, vararg stats: String): Float {
        val r = rig(backend)
        if (stats.isNotEmpty()) r.walker.addComponent(StatsComponent(stats.toMutableList()))
        r.input.digitalMove = true
        r.input.moveDirection.set(0f, 1f)
        r.run(1f)
        val from = r.feet.z
        r.run(1f)
        return from - r.feet.z
    }

    private fun jumpTopWith(backend: PhysicsBackend, vararg stats: String): Float {
        val r = rig(backend)
        if (stats.isNotEmpty()) r.walker.addComponent(StatsComponent(stats.toMutableList()))
        val floor = r.feet.y
        var top = 0f
        r.input.jumpHeld = true
        r.input.jumpPressed = true
        r.run(2f) {
            top = maxOf(top, r.feet.y - floor)
            if (r.locomotion.state == LocomotionState.AIR) r.input.jumpPressed = false
        }
        return top
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun `the moveSpeed stat multiplies the distance walked, and other stats leave it alone`(backend: PhysicsBackend) {
        val plain = walkSpeedWith(backend)
        assertEquals(plain * 1.2f, walkSpeedWith(backend, "moveSpeed=1.2"), plain * 0.02f, "$backend")
        assertEquals(plain, walkSpeedWith(backend, "strength=4"), 1e-4f, "$backend: a stat of another name")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun `the jumpHeight stat multiplies the height reached`(backend: PhysicsBackend) {
        val plain = jumpTopWith(backend)
        assertEquals(plain * 1.5f, jumpTopWith(backend, "jumpHeight=1.5"), plain * 0.08f, "$backend")
        assertEquals(plain, jumpTopWith(backend, "strength=4"), 1e-4f, "$backend: a stat of another name")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun `crouching shrinks the body and slows the walk, releasing it stands up`(backend: PhysicsBackend) {
        val r = rig(backend)
        r.input.digitalMove = true
        r.input.moveDirection.set(0f, 1f)
        r.input.crouchPressed = true
        r.run(2f)
        assertTrue(r.body.crouching && r.body.isCrouched, "$backend: crouched")
        assertEquals(r.locomotion.walkSpeed * r.locomotion.crouchSpeedScale, r.speed, 0.35f, "$backend: crouched walk speed")
        r.input.crouchPressed = false
        r.run(1f)
        assertFalse(r.body.isCrouched, "$backend: stood up")
        assertEquals(r.locomotion.walkSpeed, r.speed, 0.35f)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun `respawn puts the character's feet back where Play started`(backend: PhysicsBackend) {
        val r = rig(backend)
        val start = r.feet
        CharacterBodies.place(r.body, Vector3f(5f, 0f, 5f), Quaternionf(), Vector3f(1f, 0f, 0f))
        r.run(0.2f)
        assertTrue(r.feet.x > 4.5f, "$backend: placed: ${r.feet}")
        r.walker.requireComponent<PlayerController>().let { controller ->
            controller.waterResponse = com.pafoid.skate.engine.gameplay.WaterResponse.BAIL
            controller.respawnDelay = 0.1f
            assertTrue(com.pafoid.skate.engine.gameplay.WaterRespawns.enter(controller) { 0f })
        }
        r.run(1f)
        assertEquals(start.x, r.feet.x, 0.1f, "$backend: back at the start")
        assertEquals(start.z, r.feet.z, 0.1f)
    }
}
