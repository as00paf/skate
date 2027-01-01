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

class CharacterEdgeTest {

    private class Seen(val along: Float, val y: Float, val near: Boolean)

    private fun box(center: Vector3f, half: Vector3f, roll: Float = 0f) = GameObject("Box")
        .addComponent(Transform(center, rotation = Vector3f(0f, 0f, roll)))
        .addComponent(RigidBody3D(0f, BodyType.Static))
        .addComponent(BoxCollider3D(half))

    private fun move(
        backend: PhysicsBackend, ground: List<GameObject>, speed: Float, alongX: Boolean = true, from: Float = START,
    ): List<Seen> {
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
        val start = if (alongX) Vector3f(-from, TOP + 0.02f, 0f) else Vector3f(0f, TOP + 0.02f, -from)
        val walker = GameObject("Walker").addComponent(Transform(start)).addComponent(CharacterBody3D())
            .addComponent(input).addComponent(PlayerController()).addComponent(GroundStateComponent())
            .addComponent(LocomotionComponent().apply { walkSpeed = speed; runSpeed = speed })
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            ground.forEach(::addChild)
            addChild(walker)
        }
        manager.loadScene(scene)
        scene.isRunning = true
        repeat(20) { manager.update(DT) }
        if (alongX) input.moveDirection.set(1f, 0f) else input.moveDirection.set(0f, -1f)
        val body = walker.requireComponent<CharacterBody3D>()
        val seen = (0 until ((START + 6f) / speed / DT).toInt()).map {
            manager.update(DT)
            val at = body.getWorldPosition()
            val ground = walker.requireComponent<GroundStateComponent>().ground
            Seen(if (alongX) at.x else at.z, at.y, ground.grounded || ground.distance < 0.1f)
        }
        world.destroy()
        return seen
    }

    private fun falls(frames: List<Seen>): String? {
        var fastest = 0f
        return frames.zipWithNext().firstNotNullOfOrNull { (a, b) ->
            val drop = a.y - b.y
            val most = fastest + G * DT * DT + 0.002f
            fastest = maxOf(drop, 0f)
            "drops ${drop * 100f} cm, gravity gives ${most * 100f}, at ${b.along}".takeIf { drop > most }
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun OffAnEdge_HeFallsNoFasterThanGravityPulls(backend: PhysicsBackend) {
        val faults = listOf(0.15f, 0.3f, 1f).flatMap { height ->
            listOf(3f, 8f).flatMap { speed ->
                listOf(true, false).mapNotNull { alongX ->
                    val half = Vector3f(10f, height / 2f, 10f)
                    val center = Vector3f(if (alongX) -10f else 0f, TOP - height / 2f, if (alongX) 0f else -10f)
                    val floor = box(Vector3f(0f, TOP - height - 0.5f, 0f), Vector3f(40f, 0.5f, 40f))
                    val frames = move(backend, listOf(box(center, half), floor), speed, alongX)
                    val end = frames.last().y - TOP + height
                    val fault = falls(frames) ?: "ends $end m up".takeIf { end > 0.05f }
                    fault?.let { "$height m at $speed m/s, along x $alongX: $it" }
                }
            }
        }
        assertEquals("", faults.joinToString("\n"))
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun DownStairsAndSlopes_HeStaysOnTheGround(backend: PhysicsBackend) {
        fun stairs() = (0 until STAIRS).map { i ->
            val near = if (i == 0) -20f else (i - 1) * 0.3f
            val top = TOP - i * 0.15f
            box(Vector3f((near + i * 0.3f) / 2f, top - 1f, 0f), Vector3f((i * 0.3f - near) / 2f, 1f, 3f))
        }
        fun slope() = listOf(
            box(Vector3f(-10f, TOP - 1f, 0f), Vector3f(10f, 1f, 3f)),
            box(Vector3f(0f, TOP, 0f).add(Vector3f(10f, -1f, 0f).rotateZ(SLOPE)), Vector3f(10f, 1f, 3f), DEGREES),
        )
        val faults = listOf("stairs" to ::stairs, "slope" to ::slope).flatMap { (name, ground) ->
            listOf(3f, 8f).mapNotNull { speed ->
                val frames = move(backend, ground(), speed).filter { it.along < 5f }
                val off = frames.filter { !it.near }
                "$name at $speed m/s: off the ground at ${off.map { it.along }}".takeIf { off.isNotEmpty() }
            }
        }
        assertEquals("", faults.joinToString("\n"))
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun OverTheJointsOfLevelBlocks_HeStaysOnTheGround(backend: PhysicsBackend) {
        val faults = (0 until 8).mapNotNull { i ->
            val blocks = (0 until 5).map { k ->
                val near = if (k == 0) -20f else (k - 1) * 2f
                val width = if (k % 2 == 1) 0.15f else 2.5f
                box(Vector3f((near + k * 2f) / 2f, TOP - 0.15f, 0f), Vector3f((k * 2f - near) / 2f, 0.15f, width))
            }
            val from = START + i * 0.0183f
            val frames = move(backend, blocks, 8f, from = from).filter { it.along in -2f..7.5f }
            val highest = frames.maxOf { it.y } - TOP
            "from $from: up to $highest m".takeIf { highest > 0.03f || frames.any { !it.near } }
        }
        assertEquals("", faults.joinToString("\n"))
    }

    private companion object {
        const val DT = 1f / 60f
        const val G = 9.81f
        const val START = 3f
        const val TOP = 4f
        const val STAIRS = 20
        const val DEGREES = -30f
        val SLOPE = Math.toRadians(DEGREES.toDouble()).toFloat()
    }
}
