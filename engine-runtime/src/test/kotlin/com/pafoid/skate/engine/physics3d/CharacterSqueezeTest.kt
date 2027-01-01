package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.CharacterScenes.DT
import com.pafoid.skate.engine.physics3d.CharacterScenes.box
import com.pafoid.skate.engine.physics3d.CharacterScenes.character
import com.pafoid.skate.engine.physics3d.CharacterScenes.characterObject
import com.pafoid.skate.engine.physics3d.CharacterScenes.feet
import com.pafoid.skate.engine.physics3d.CharacterScenes.ground
import com.pafoid.skate.engine.physics3d.CharacterScenes.walk
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.hypot
import kotlin.math.max

/** A crate between two characters, one of which walks into it. */
class CharacterSqueezeTest {

    private class Push(val moved: Float, val speed: Float, val height: Float, val crate: Vector3f)

    /** Three seconds of walking at [speed]; the other character brakes, as a player who stands does. */
    private fun push(backend: PhysicsBackend, mass: Float, tilt: Float, speed: Float): Push {
        val world = PhysicsBackends.create(backend)
        try {
            world.ground()
            val crate = world.box(Vector3f(1.3f, 0.52f, 0f), Vector3f(0.5f), mass, rotationZ = tilt, name = "Crate")
            val walker = world.character(characterObject(Vector3f()))
            val other = world.character(characterObject(Vector3f(2.6f, 0f, 0f)))
            var moved = 0f
            var gained = 0f
            var height = 0f
            repeat(STEPS) {
                val before = other.feet()
                walker.linearVelocity = Vector3f(speed, walker.linearVelocity.y, 0f)
                other.linearVelocity = braked(other.linearVelocity)
                step(world, walker, other)
                val after = other.feet()
                moved = max(moved, hypot(after.x - before.x, after.z - before.z) / DT)
                gained = max(gained, other.linearVelocity.let { hypot(it.x, it.z) })
                height = max(height, after.y)
            }
            val crateAt = crate.requireComponent<RigidBody3D>().rawBody.orFail().getLocation(Vector3f())
            return Push(moved, gained, height, crateAt)
        } finally {
            world.destroy()
        }
    }

    private fun braked(velocity: Vector3f): Vector3f {
        val speed = hypot(velocity.x, velocity.z)
        val kept = if (speed > 0f) max(0f, speed - BRAKE * DT) / speed else 0f
        return velocity.mul(kept, 1f, kept)
    }

    private fun step(world: IPhysics3D, vararg characters: ICharacterHandle) {
        characters.forEach { (it as? RigidBodyCharacter)?.beforeStep(DT) }
        world.step(DT)
        characters.forEach { (it as? RigidBodyCharacter)?.update() }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun CrateBetweenCharacters_MovesTheSecondNoFasterThanTheFirstWalks(backend: PhysicsBackend) {
        for (mass in listOf(10f, 25f)) for (tilt in listOf(0f, 30f)) for (speed in listOf(2f, 5f, 8f)) {
            val push = push(backend, mass, tilt, speed)
            val case = "$mass kg, $tilt degrees, $speed m/s"
            assertTrue(push.moved <= speed * 1.01f, "$case: moved at ${push.moved} m/s")
            assertTrue(push.speed <= speed * 1.01f, "$case: got ${push.speed} m/s")
            assertTrue(push.height < 0.3f, "$case: lifted ${push.height} m")
            assertTrue(push.crate.x > 1.8f, "$case: the crate moved to ${push.crate}")
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun CrateWithNobodyBehindIt_IsPushedAhead(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend)
        try {
            world.ground()
            val crate = world.box(Vector3f(1.5f, 0.5f, 0f), Vector3f(0.5f), mass = 25f, name = "Crate")
            val walker = world.character(characterObject(Vector3f()))
            world.walk(walker, 2f, 0f, 90)

            val x = crate.requireComponent<RigidBody3D>().rawBody.orFail().getLocation(Vector3f()).x
            assertTrue(x > 1.8f, "the crate moved: x=$x")
        } finally {
            world.destroy()
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun CrateBetweenCharacters_OnAMovingPlatform_LeavesBothAboard(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend)
        try {
            val platform = GameObject("Platform").apply {
                addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
                addComponent(RigidBody3D(0f, BodyType.Kinematic))
                addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f)))
                world.add(this)
            }
            val body = platform.requireComponent<RigidBody3D>().rawBody.orFail()
            world.box(Vector3f(1f, 0.5f, 0f), Vector3f(0.5f), mass = 25f, name = "Crate")
            val walker = world.character(characterObject(Vector3f(0.1f, 0f, 0f)))
            val other = world.character(characterObject(Vector3f(1.9f, 0f, 0f)))
            repeat(30) { step(world, walker, other) }
            body.linearVelocity = Vector3f(0f, 0f, 4f)
            repeat(STEPS) {
                walker.linearVelocity = Vector3f(1f, walker.linearVelocity.y, 0f)
                other.linearVelocity = braked(other.linearVelocity)
                step(world, walker, other)
            }

            val z = body.getLocation(Vector3f()).z
            assertTrue(z > 10f, "the platform moved: $z")
            assertEquals(z, other.feet().z, 1f)
            assertEquals(z, walker.feet().z, 1f)
        } finally {
            world.destroy()
        }
    }

    private companion object {
        const val STEPS = 180
        const val BRAKE = 20f
    }
}
