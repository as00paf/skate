package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplaySettings
import com.pafoid.skate.engine.ecs.replay.addReplay
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.EditModePhysicsHarness
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

class PhysicsSystemEditInPlayTest {

    private fun box(name: String, at: Vector3f, type: BodyType, half: Vector3f = Vector3f(0.5f)) = GameObject(name)
        .addComponent(Transform(Vector3f(at)))
        .addComponent(RigidBody3D(if (type == BodyType.Static) 0f else 1f, type))
        .addComponent(BoxCollider3D(half))

    private val GameObject.at: Vector3f get() = requireComponent<Transform>().translation
    private val GameObject.bodyAt: Vector3f get() = requireComponent<RigidBody3D>().getWorldPosition()

    private fun assertNear(expected: Vector3f, actual: Vector3f, message: String) =
        assertTrue(expected.distance(actual) < 0.02f, "$message: expected $expected but was $actual")

    @ParameterizedTest
    @MethodSource("bodiesPlayingAndPaused")
    fun EditInPlay_MovesTheObjectAndItsBody(backend: PhysicsBackend, type: BodyType, paused: Boolean) {
        val cube = box("Cube", Vector3f(0f, 5f, 0f), type)
        EditModePhysicsHarness(cube, backend = backend).use { h ->
            h.play(frames = 10)
            h.manager.paused = paused

            cube.at.set(3f, 20f, -2f)
            cube.requireComponent<Transform>().rotation.set(0f, 90f, 0f)
            h.frame(1f / 60f)

            val moved = Vector3f(3f, 20f, -2f)
            assertNear(moved, cube.at, "the object")
            assertNear(moved, cube.bodyAt, "its body")
            assertEquals(90f, cube.requireComponent<Transform>().rotation.y, 0.1f)

            h.manager.paused = false
            repeat(30) { h.frame(1f / 60f) }
            assertEquals(3f, cube.at.x, 1e-3f, "it stays there")
            when (type) {
                BodyType.Dynamic -> assertTrue(cube.at.y < 19.5f, "it falls from there")
                else -> assertNear(moved, cube.at, "later")
            }
        }
    }

    @ParameterizedTest
    @MethodSource("playingAndPaused")
    fun EditInPlay_MovesACharacter(backend: PhysicsBackend, paused: Boolean) {
        val walker = GameObject("Walker").addComponent(Transform()).addComponent(CharacterBody3D())
        val floor = box("Floor", Vector3f(0f, -0.5f, 0f), BodyType.Static, Vector3f(20f, 0.5f, 20f))
        EditModePhysicsHarness(floor, walker, backend = backend).use { h ->
            h.play(frames = 10)
            h.manager.paused = paused

            walker.at.set(6f, 0f, 4f)
            h.frame(1f / 60f)

            val character = requireNotNull(walker.requireComponent<CharacterBody3D>().rawCharacter)
            assertNear(Vector3f(6f, 0f, 4f), character.getPosition(Vector3f()), "the character")
            h.manager.paused = false
            repeat(10) { h.frame(1f / 60f) }
            assertNear(Vector3f(6f, 0f, 4f), walker.at, "the object")
        }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun EditInPlay_OfAParent_MovesItsChildBody(backend: PhysicsBackend) {
        val wall = box("Wall", Vector3f(1f, 0f, 0f), BodyType.Static)
        val house = GameObject("House").addComponent(Transform()).apply { addChild(wall) }
        EditModePhysicsHarness(house, backend = backend).use { h ->
            h.play(frames = 5)

            house.at.set(10f, 0f, 0f)
            h.frame(1f / 60f)

            assertNear(Vector3f(11f, 0f, 0f), wall.bodyAt, "the child's body")
            assertNear(Vector3f(1f, 0f, 0f), wall.at, "the child's place in its parent")
        }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun EditInPlay_OfAFloor_LetsABodyAtRestOnItFall(backend: PhysicsBackend) {
        val floor = box("Floor", Vector3f(0f, -0.5f, 0f), BodyType.Static, Vector3f(5f, 0.5f, 5f))
        val crate = box("Crate", Vector3f(0f, 0.5f, 0f), BodyType.Dynamic)
        EditModePhysicsHarness(floor, crate, backend = backend).use { h ->
            h.play(frames = 300)
            assertEquals(0, h.world.activeBodyCount, "the crate sleeps")

            floor.at.set(50f, -0.5f, 0f)
            repeat(30) { h.frame(1f / 60f) }

            assertTrue(crate.at.y < 0f, "the crate fell to ${crate.at.y}")
        }
    }

    private class DrawnElsewhere(private val go: GameObject) : System() {
        override val phase = SystemPhase.LATE_UPDATE

        override fun update(dt: Float) {
            go.requireComponent<Transform>().translation.x = 40f
        }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun EditInPlay_APoseASystemOrTheInterpolationWrote_IsNotAnEdit(backend: PhysicsBackend) {
        val drawn = box("Drawn", Vector3f(0f, 50f, 0f), BodyType.Dynamic)
        val plain = box("Plain", Vector3f(5f, 50f, 0f), BodyType.Dynamic)
        val systems = listOf(DrawnElsewhere(drawn))
        EditModePhysicsHarness(drawn, plain, backend = backend, extraSystems = systems).use { h ->
            h.play(frames = 1)
            repeat(144) { h.frame(1f / 144f) }

            assertEquals(0f, drawn.bodyAt.x, 1e-3f, "only what is drawn moved")
            listOf(drawn, plain).forEach {
                val speed = -it.requireComponent<RigidBody3D>().linearVelocity.y
                assertEquals(9.8f, speed, 0.5f, "${it.name} fell freely for a second")
            }
        }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun EditInPlay_LeavingAReplay_IsNotAnEdit(backend: PhysicsBackend) {
        val cube = box("Cube", Vector3f(0f, 50f, 0f), BodyType.Dynamic)
        EditModePhysicsHarness(cube, backend = backend).use { h ->
            val settings = ReplaySettings(seconds = 5f, recordRate = 60f, entities = 16, movingEntities = 4)
            val recorder = h.manager.addReplay(settings)
            h.play(frames = 60)
            val body = cube.requireComponent<RigidBody3D>()
            val speed = body.linearVelocity.y

            h.scene.replay = recorder.playback()
            repeat(5) { h.frame(1f / 60f) }
            assertTrue(cube.at.y > 49f, "the replay shows the start of the fall")
            h.scene.replay = null
            h.frame(1f / 60f)

            assertTrue(body.linearVelocity.y <= speed, "it falls on at the speed it had")
        }
    }

    companion object {
        @JvmStatic
        fun playingAndPaused(): List<Arguments> =
            PhysicsBackends.core().flatMap { backend -> listOf(false, true).map { Arguments.of(backend, it) } }

        @JvmStatic
        fun bodiesPlayingAndPaused(): List<Arguments> = PhysicsBackends.core().flatMap { backend ->
            BodyType.entries.flatMap { type -> listOf(false, true).map { Arguments.of(backend, type, it) } }
        }
    }
}
