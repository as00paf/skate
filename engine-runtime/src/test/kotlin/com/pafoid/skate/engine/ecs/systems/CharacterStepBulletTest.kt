package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A walker with the skater's dynamic capsule climbs real collision steps. */
class CharacterStepBulletTest {

    private val worlds = mutableListOf<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private class Climb(val end: Vector3f, val overshoot: Float, val trace: String)

    /** Walks toward +Z over steps [RUN_LENGTH] metres deep, the first at z = 0, and on along the top. */
    private fun climb(riser: Float, steps: Int, stick: Float, from: Float = -1.5f, dt: Float = 1f / 60f): Climb {
        val physicsWorld = PhysicsBackends.create(PhysicsBackend.BULLET).also { worlds += it }
        val physics = PhysicsSystem(mockk(relaxed = true), null, physicsWorld)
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
        val walker = GameObject("Walker")
            .addComponent(Transform(Vector3f(0f, 0.02f, from)))
            .addComponent(RigidBody3D(180f).apply {
                useCCD = true
                friction = 1.2f
                linearDamping = 0.2f
            })
            .addComponent(CapsuleCollider3D(radius = 0.2f, height = 1.42f, offset = Vector3f(0f, 0.91f, 0f)))
            .addComponent(input)
            .addComponent(PlayerController())
            .addComponent(GroundStateComponent())
            .addComponent(LocomotionComponent())
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(box(Vector3f(0f, -0.5f, 0f), Vector3f(15f, 0.5f, 15f)))
            repeat(steps) { i ->
                val face = i * RUN_LENGTH
                val center = Vector3f(0f, (i + 0.5f) * riser, (face + TOP_END) / 2f)
                addChild(box(center, Vector3f(2f, riser / 2f, (TOP_END - face) / 2f)))
            }
            addChild(walker)
        }
        manager.loadScene(scene)
        scene.isRunning = true
        repeat((0.5f / dt).toInt()) { manager.update(dt) }

        val body = walker.requireComponent<RigidBody3D>()
        input.moveDirection.set(0f, -stick)
        var overshoot = 0f
        val trace = StringBuilder()
        repeat((SECONDS / dt).toInt()) { frame ->
            manager.update(dt)
            val p = body.getWorldPosition()
            val step = if (p.z < -REACH) 0 else ((p.z + REACH) / RUN_LENGTH).toInt().coerceAtMost(steps - 1) + 1
            overshoot = maxOf(overshoot, p.y - step * riser)
            val ground = walker.requireComponent<GroundStateComponent>()
            if (ground.climb.active) trace.append("%d: z %.3f y %.3f\n".format(frame, p.z, p.y))
        }
        return Climb(body.getWorldPosition(), overshoot, trace.toString())
    }

    private fun box(center: Vector3f, half: Vector3f) = GameObject("Box")
        .addComponent(Transform(center))
        .addComponent(RigidBody3D(0f, BodyType.Static))
        .addComponent(BoxCollider3D(half))

    @Test
    fun AWalker_OntoACurbOrUpAStair_NeverRisesAboveTheStep() {
        for ((riser, steps) in listOf(0.11f to 1, 0.17f to 1, 0.17f to 3)) {
            for (stick in listOf(WALK, RUN)) {
                val climb = climb(riser, steps, stick)
                val what = "$steps steps of $riser m at $stick: ${climb.trace}"
                assertTrue(climb.overshoot < 0.03f, "rose ${climb.overshoot} m above the step, $what")
                assertEquals(steps * riser, climb.end.y, 0.01f, "on top, $what")
                assertTrue(climb.end.z > steps * RUN_LENGTH, "past the steps, $what")
            }
        }
    }

    @Test
    fun AWalker_AlreadyAgainstTheCurb_StillStepsUp() {
        val climb = climb(0.17f, steps = 1, WALK, from = -0.21f)
        assertTrue(climb.overshoot < 0.03f, climb.trace)
        assertEquals(0.17f, climb.end.y, 0.01f, climb.trace)
    }

    @Test
    fun AWalker_WithFramesShorterThanThePhysicsStep_DoesNotOvershoot() {
        val climb = climb(0.17f, steps = 1, RUN, dt = 1f / 144f)
        assertTrue(climb.overshoot < 0.03f, climb.trace)
        assertEquals(0.17f, climb.end.y, 0.01f, climb.trace)
    }

    private companion object {
        const val WALK = 0.4f
        const val RUN = 1f
        const val RUN_LENGTH = 0.3f
        const val SECONDS = 1.7f
        const val TOP_END = 14f

        /** The step is reachable this far before its face. */
        const val REACH = 0.65f
    }
}
