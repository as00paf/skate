package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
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
import com.pafoid.skate.engine.events.CharacterGroundedChanged
import com.pafoid.skate.engine.events.CharacterMoveRefused
import com.pafoid.skate.engine.events.CharacterPostureChanged
import com.pafoid.skate.engine.events.CharacterTraversalChanged
import com.pafoid.skate.engine.gameplay.traversal.MoveRefusal
import com.pafoid.skate.engine.gameplay.traversal.MoveRefusalReason
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.test.assertEquals

class CharacterStatusSystemTest {

    private val worlds = ArrayList<IPhysics3D>()
    private val events = EventSystem()
    private val heard = ArrayList<String>()

    init {
        events.subscribe<CharacterTraversalChanged> { heard += "${it.from}>${it.to}" }
        events.subscribe<CharacterPostureChanged> { heard += "${it.from}>${it.to}" }
        events.subscribe<CharacterGroundedChanged> { heard += if (it.grounded) "landed" else "left" }
        events.subscribe<CharacterMoveRefused> { heard += "${it.move} ${it.reason}" }
    }

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun box(name: String, at: Vector3f, half: Vector3f) = GameObject(name)
        .addComponent(Transform(at)).addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(half))

    private inner class Course(backend: PhysicsBackend) {
        val input = InputStateComponent(source = InputSource.NONE)
        val body = CharacterBody3D()
        private val manager = SystemManager()

        init {
            val world = PhysicsBackends.create(backend).also { worlds += it }
            val physics = PhysicsSystem(mockk(relaxed = true), null, world)
            val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
            listOf(
                physics, PhysicsFrameSystem(physics), GroundProbeSystem(physics.groundQueries), RespawnSystem(),
                TraversalSystem(cameras, null, physics.queries), LocomotionSystem(cameras), CharacterMotionSystem(),
                CharacterStatusSystem(events),
            ).forEach(manager::addSystem)
            manager.start()
            val scene = Scene().apply {
                addComponent(ScenePhysicsComponent())
                addChild(box("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(10f, 0.5f, 40f)))
                addChild(box("Block", Vector3f(0f, 0.5f, -8.2f), Vector3f(3f, 0.5f, 0.2f)))
                addChild(box("Wall", Vector3f(0f, 2f, -20f), Vector3f(5f, 2f, 0.5f)))
                addChild(
                    GameObject("Runner").addComponent(Transform(Vector3f(0f, 0.05f, 0f))).addComponent(body)
                        .addComponent(input).addComponent(PlayerController()).addComponent(GroundStateComponent())
                        .addComponent(LocomotionComponent(runSpeed = 6f, acceleration = 32f))
                        .addComponent(TraversalComponent()),
                )
            }
            manager.loadScene(scene)
            scene.isRunning = true
        }

        fun frames(n: Int) = repeat(n) { manager.update(1f / 60f) }

        fun forward(sprint: Boolean) {
            input.moveDirection.set(0f, 1f)
            input.sprintPressed = sprint
        }

        fun until(z: Float) {
            var left = 600
            while (body.getWorldPosition().z > z && left-- > 0) frames(1)
        }

        fun tapJump() {
            input.jumpPressed = true
            frames(1)
            input.jumpPressed = false
        }

        fun said(): List<String> = heard.toList().also { heard.clear() }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun ARunThroughACourse_TellsEachChangeOnce(backend: PhysicsBackend) {
        val course = Course(backend)
        course.frames(60)
        assertEquals(emptyList(), course.said(), "standing where the scene put it")

        course.forward(sprint = true)
        course.until(-11f)
        assertEquals(listOf("NONE>VAULT", "left", "VAULT>NONE", "landed"), course.said(), "a run over the block")

        course.input.moveDirection.set(0f, 0f)
        course.input.sprintPressed = false
        course.frames(60)
        course.input.crouchPressed = true
        course.frames(30)
        course.input.crouchPressed = false
        course.frames(30)
        assertEquals(listOf("STAND>CROUCH", "CROUCH>STAND"), course.said(), "crouch held for half a second")

        course.forward(sprint = false)
        course.frames(300)
        assertEquals(emptyList(), course.said(), "walking up to the wall")
        repeat(2) {
            course.tapJump()
            course.frames(90)
            assertEquals(listOf("GRAB TOO_HIGH", "left", "landed"), course.said(), "press $it at a 4 m wall")
        }
    }

    @Test
    fun ARefusalTriedEveryFrame_IsToldOnce_AndAgainAfterItEnded() {
        val traversal = TraversalComponent()
        val system = CharacterStatusSystem(events)
        val scene = Scene().apply {
            addChild(
                GameObject("Runner").addComponent(Transform()).addComponent(PlayerController())
                    .addComponent(GroundStateComponent()).addComponent(traversal),
            )
        }
        system.init(scene)
        fun frame(refusal: MoveRefusal?) {
            traversal.refusal = refusal
            system.update(1f / 60f)
        }
        fun blocked() = MoveRefusal(TraversalState.VAULT, MoveRefusalReason.BLOCKED, pressed = false)
        repeat(5) { frame(blocked()) }
        assertEquals(1, heard.size, "$heard")
        frame(null)
        frame(blocked())
        assertEquals(2, heard.size, "$heard")
        val pressed = MoveRefusal(TraversalState.VAULT, MoveRefusalReason.BLOCKED, pressed = true)
        repeat(3) { frame(pressed) }
        assertEquals(3, heard.size, "a refusal that stays because traversal stopped updating is not a new one: $heard")
    }
}
