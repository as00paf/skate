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
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.hypot

class TraversalGapTest {

    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun box(name: String, at: Vector3f, half: Vector3f) = GameObject(name)
        .addComponent(Transform(at)).addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(half))

    private class Frame(val feet: Vector3f, val velocity: Vector3f, val state: TraversalState) {
        val speed get() = hypot(velocity.x, velocity.z)
    }

    /** Sprints toward -Z from [x], and presses jump whenever [jump] says so for the feet's z on the ground. */
    private fun sprint(
        backend: PhysicsBackend, fps: Int, x: Float, seconds: Float, jump: (Float) -> Boolean,
    ): List<Frame> {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val manager = SystemManager().apply {
            addSystem(physics)
            addSystem(PhysicsFrameSystem(physics))
            addSystem(GroundProbeSystem(physics.groundQueries))
            addSystem(RespawnSystem())
            addSystem(TraversalSystem(cameras, null, physics.queries))
            addSystem(LocomotionSystem(cameras))
            addSystem(CharacterMotionSystem())
            start()
        }
        val traversal = TraversalComponent()
        val input = InputStateComponent(source = InputSource.NONE)
        val body = CharacterBody3D()
        val ground = GroundStateComponent()
        val walker = GameObject("Walker")
            .addComponent(Transform(Vector3f(x, 0.05f, 0f))).addComponent(body).addComponent(input)
            .addComponent(PlayerController()).addComponent(ground)
            .addComponent(LocomotionComponent(runSpeed = RUN_SPEED, acceleration = 32f)).addComponent(traversal)
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(box("Floor", Vector3f(0f, -0.5f, -20f), Vector3f(17.25f, 0.5f, 24.25f)))
            addChild(box("Wall", Vector3f(17.25f, 2.5f, -20f), Vector3f(0.25f, 2.5f, 24f)))
            addChild(box("End", Vector3f(0f, 2.5f, END_Z - 0.25f), Vector3f(17.5f, 2.5f, 0.25f)))
            addChild(box("Block", Vector3f(15f, 0.55f, BLOCK_Z - 0.3f), Vector3f(1.5f, 0.55f, 0.3f)))
            addChild(walker)
        }
        manager.loadScene(scene)
        scene.isRunning = true
        input.sprintPressed = true
        return (0 until (seconds * fps).toInt()).map { frame ->
            input.moveDirection.set(0f, if (frame > fps / 2) 1f else 0f)
            input.jumpPressed = ground.ground.standing && jump(body.getWorldPosition().z)
            input.jumpHeld = true
            manager.update(1f / fps)
            Frame(body.getWorldPosition(), Vector3f(body.linearVelocity), traversal.state)
        }
    }

    @ParameterizedTest
    @CsvSource("BULLET,30", "BULLET,60", "BULLET,144", "JOLT,30", "JOLT,60", "JOLT,144")
    fun TraversalGap_SprintingAndJumpingAlongTheWall_NeverLaunches_NorVaultsEarly(backend: PhysicsBackend, fps: Int) {
        val jumps = mapOf<String, (Float) -> Boolean>(
            "well before the block" to { z -> z in -3.5f..-2f }, "just before it" to { z -> z in -6.5f..-5f },
            "at it" to { z -> z < -7f }, "all the time" to { true }, "never" to { false },
        )
        var wallRuns = 0
        jumps.forEach { (name, jump) ->
            val frames = sprint(backend, fps, GAP_X, 8f, jump)
            val at = "$backend at $fps fps, jumping $name"
            assertTrue(frames.maxOf { it.speed } <= RUN_SPEED * 1.1f, "$at: ${frames.maxOf { it.speed }} m/s")
            frames.windowed(fps / 2).forEach { half ->
                val run = half.first().feet.z - half.last().feet.z
                assertTrue(run <= RUN_SPEED * 0.5f * 1.2f, "$at: $run m in half a second from ${half.first().feet}")
            }
            val inside = frames.all { it.feet.z > END_Z && it.feet.x < 17f && it.feet.y > -0.1f }
            assertTrue(inside, "$at: through a wall, ${frames.last().feet}")
            assertTrue(frames.none { it.state == TraversalState.VAULT }, "$at: the block is beside the way")
            if (frames.any { it.state == TraversalState.WALL_RUN_SIDE }) wallRuns++
        }
        assertTrue(wallRuns >= 2, "$backend at $fps fps: runs along the wall, $wallRuns")
    }

    @ParameterizedTest
    @CsvSource("BULLET,30", "BULLET,60", "BULLET,144", "JOLT,30", "JOLT,60", "JOLT,144")
    fun TraversalGap_SprintingAtTheBlock_VaultsItCloseBy(backend: PhysicsBackend, fps: Int) {
        val frames = sprint(backend, fps, 15f, 3f) { false }
        val start = frames.indexOfFirst { it.state == TraversalState.VAULT }
        val at = "$backend at $fps fps"
        assertTrue(start > 0, "$at: no vault, ${frames.last().feet}")
        assertTrue(frames[start].feet.z - BLOCK_Z in 0f..1.7f, "$at: from ${frames[start].feet}")
        assertTrue(frames.last().feet.z < BLOCK_Z - 1f, "$at: over it, ${frames.last().feet}")
        val after = frames.drop(start).dropWhile { it.state == TraversalState.VAULT }.maxOf { it.speed }
        assertTrue(after <= RUN_SPEED * 1.1f, "$at: leaves the vault at $after m/s")
    }

    private companion object {
        const val RUN_SPEED = 8f

        /** Touching the wall, 0.2 m beside the block's edge. */
        const val GAP_X = 16.7f
        const val BLOCK_Z = -7.7f
        const val END_Z = -44f
    }
}
