package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateparkShapes
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class KickerWalkTest {

    private fun solid(at: Vector3f) = GameObject("Solid").addComponent(Transform(at))
        .addComponent(RigidBody3D(0f, BodyType.Static))

    private fun GameObject.withBody(native: Boolean) = if (native) {
        addComponent(CharacterBody3D())
    } else {
        addComponent(RigidBody3D(180f).apply { friction = 1.2f })
            .addComponent(CapsuleCollider3D(radius = 0.2f, height = 1.42f, offset = Vector3f(0f, 0.91f, 0f)))
    }

    private fun fault(backend: PhysicsBackend, native: Boolean, start: Float): String? {
        val world = PhysicsBackends.create(backend)
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val manager = SystemManager().apply {
            addSystem(physics)
            addSystem(PhysicsFrameSystem(physics))
            addSystem(GroundProbeSystem(physics.groundQueries))
            addSystem(LocomotionSystem(cameras))
            addSystem(CharacterMotionSystem())
            start()
        }
        val input = InputStateComponent(source = InputSource.AI).apply { worldMove = true }
        val walker = GameObject("Walker").addComponent(Transform(Vector3f(0f, 0.02f, start))).withBody(native)
            .addComponent(input).addComponent(PlayerController()).addComponent(GroundStateComponent())
            .addComponent(LocomotionComponent())
        val kicker = SkateparkShapes.kicker(HEIGHT)
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(solid(Vector3f(0f, -0.5f, 0f)).addComponent(BoxCollider3D(Vector3f(15f, 0.5f, 15f))))
            addChild(solid(Vector3f()).addComponent(CompoundHullCollider3D(kicker.hulls)))
            addChild(walker)
        }
        manager.loadScene(scene)
        scene.isRunning = true
        input.moveDirection.set(0f, WALK)
        val body = requireNotNull(CharacterBodies.of(walker))
        val climbedAt = (0 until FRAMES).mapNotNull {
            manager.update(1f / 60f)
            val at = CharacterBodies.feet(body, 0f)
            at.takeIf { walker.requireComponent<GroundStateComponent>().climb.active }
        }
        val end = CharacterBodies.feet(body, 0f).z
        world.destroy()
        return when {
            climbedAt.isNotEmpty() -> "from $start: takes the ramp for a step at ${climbedAt.first()}"
            end > -1f -> "from $start: stops at $end"
            else -> null
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun UpAKicker_TheRampIsNeverAStep(backend: PhysicsBackend) {
        val faults = listOf(false, true).flatMap { native ->
            (0 until 8).mapNotNull { fault(backend, native, 1.5f + it * 0.013f)?.let { f -> "character $native $f" } }
        }
        assertEquals("", faults.joinToString("\n"))
    }

    private companion object {
        const val HEIGHT = 0.5f
        const val WALK = 0.4f
        const val FRAMES = 200
    }
}
