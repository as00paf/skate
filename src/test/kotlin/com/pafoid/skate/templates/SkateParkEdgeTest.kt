package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.File
import kotlin.io.path.createTempDirectory

class SkateParkEdgeTest {

    private class Ride(val from: Vector3f, val degrees: Float, val speed: Float) {
        override fun toString() = "from $from at $degrees degrees, $speed m/s"
    }

    private class Park(backend: PhysicsBackend) : AutoCloseable {
        private val dir: File = createTempDirectory("edge").toFile()
        private val world = PhysicsBackends.create(backend)
        private val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true), physics3d = world)
        private val scene = DiskSceneRig(dir, RepoSkaterAssets().manager())
            .load(running = listOf(GameObjectManager(), TransformSystem(), physics))
        private val skater = scene.children.single { it.name == "Skater" }
        private val ground = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        private val cameras = mockk<CameraManager>(relaxed = true)
            .also { every { it.camera } returns CameraComponent() }
        private val chain = CharacterSystemsChain(cameras).init(scene)
        private val animations = AnimationSystem().also { it.init(scene) }
        private val transforms = TransformSystem().also { it.init(scene) }
        private val input = skater.requireComponent<InputStateComponent>()
        private val skate = skater.requireComponent<SkateStateComponent>()
        val body = skater.requireComponent<RigidBody3D>()
        val character = SkateCharacter.of(skater).orFail()

        init {
            scene.start()
            scene.isRunning = true
            step(30)
            character.mounted = true
        }

        fun step(frames: Int, x: Float = 0f, y: Float = 0f) {
            input.moveDirection.set(x, y)
            repeat(frames) {
                physics.fixedUpdate(DT)
                ground.fixedUpdate(DT)
                chain.update(DT)
                animations.update(DT)
                transforms.update(DT)
            }
        }

        fun stuck(ride: Ride): String? {
            val yaw = Math.toRadians(ride.degrees.toDouble()).toFloat()
            character.respawn()
            body.rawBody.orFail().setLocation(Vector3f(ride.from))
            body.setRotation(Quaternionf().rotateY(yaw))
            body.linearVelocity = Vector3f(0f, 0f, ride.speed).rotateY(yaw)
            step(150)
            val pushed = way(0f)
            if (pushed.length() >= ROLLED_METRES) return null
            val heading = MotionMath.yawOfRotation(body.getRotation())
            val alongWall = MotionMath.wrapAngle(MotionMath.yawOfDirection(pushed) - heading)
            val steered = way(if (alongWall > 0f) -1f else 1f)
            return "$ride: ${skate.state} at ${body.getWorldPosition()}".takeIf { steered.length() < ROLLED_METRES }
        }

        private fun way(steer: Float): Vector3f {
            val from = body.getWorldPosition()
            step(120, steer, 1f)
            return body.getWorldPosition().sub(from)
        }

        override fun close() {
            world.destroy()
            dir.deleteRecursively()
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Gap_HeRollsOnFromEveryEdge_WithinTwoSecondsOfAPush(backend: PhysicsBackend) = Park(backend).use { park ->
        assertEquals(emptyList<String>(), rides().mapNotNull(park::stuck))
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun TheBody_SlidesOnTheBoard_AndGripsOnFoot(backend: PhysicsBackend) = Park(backend).use { park ->
        park.step(1)
        assertEquals(0f, park.body.rawBody.orFail().friction)
        park.character.mounted = false
        park.step(1)
        assertEquals(park.body.friction, park.body.rawBody.orFail().friction)
    }

    private fun rides(): List<Ride> = listOf(-0.9f, -0.4f, 0.9f).flatMap { x ->
        listOf(-60f, -10f, 20f).flatMap { degrees ->
            listOf(0.6f, 1.5f, 5f).flatMap { speed ->
                listOf(
                    Ride(Vector3f(x, 0.1f, 9f), degrees, speed), Ride(Vector3f(x, 1.4f, 11f), degrees, speed),
                    Ride(Vector3f(x, 1.4f, 13f), degrees + 180f, speed),
                )
            }
        }
    }

    private companion object {
        const val DT = 1f / 60f
        const val ROLLED_METRES = 0.5f
    }
}
