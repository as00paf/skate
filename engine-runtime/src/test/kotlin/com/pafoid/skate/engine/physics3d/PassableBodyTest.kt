package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.simple.SimplePhysics3D
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class PassableBodyTest {
    private var world: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun create(backend: PhysicsBackend): IPhysics3D =
        (if (backend == PhysicsBackend.SIMPLE) SimplePhysics3D() else PhysicsBackends.create(backend)).also {
            it.setGravity(Vector3f())
            world = it
        }

    private fun IPhysics3D.box(name: String, z: Float): GameObject = GameObject(name)
        .addComponent(Transform(Vector3f(0f, 0f, z)))
        .addComponent(BoxCollider3D(halfExtents = Vector3f(0.5f)))
        .addComponent(RigidBody3D(mass = 1f, bodyType = BodyType.Dynamic).also { it.friction = 0f })
        .also { add(it) }

    /** A heavy body at [z], in the way of anything that moves along +X from the origin of that lane. */
    private fun IPhysics3D.obstacle(z: Float): IRigidBodyHandle =
        createRigidBody(ColliderShape.Capsule(0.3f, 0.1f, 1), 500f).also { it.setLocation(Vector3f(1.2f, 0f, z)) }

    private fun IPhysics3D.pushAlongX(vararg boxes: GameObject): List<Float> {
        repeat(120) {
            boxes.forEach { it.requireComponent<RigidBody3D>().linearVelocity = Vector3f(2f, 0f, 0f) }
            step(1f / 60f)
        }
        return boxes.map { it.requireComponent<RigidBody3D>().getWorldPosition().x }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun PassableBody_LetsCharactersThrough_NotProps(backend: PhysicsBackend) {
        val world = create(backend)
        val walker = world.box("Walker", 0f).addComponent(PlayerController())
        val crate = world.box("Crate", 20f)
        listOf(0f, 20f).forEach { world.setPassable(world.obstacle(it), true) }
        val (walked, slid) = world.pushAlongX(walker, crate)
        assertTrue(walked > 3.9f, "the character is held back at $walked")
        assertTrue(slid < 3.5f, "the crate went through to $slid")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun BodyNoLongerPassable_BlocksAgain(backend: PhysicsBackend) {
        val world = create(backend)
        val walker = world.box("Walker", 0f).addComponent(PlayerController())
        val obstacle = world.obstacle(0f)
        world.setPassable(obstacle, true)
        world.step(1f / 60f)
        world.setPassable(obstacle, false)
        val (walked) = world.pushAlongX(walker)
        assertTrue(walked < 3.5f, "the character went through to $walked")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun Queries_SkipAPassableBody(backend: PhysicsBackend) {
        val world = create(backend)
        val obstacle = world.obstacle(0f)
        val from = Vector3f()
        val to = Vector3f(3f, 0f, 0f)
        val probe = ColliderShape.Capsule(0.1f, 1e-3f, 1)
        assertNotNull(world.raycast(from, to))
        world.setPassable(obstacle, true)
        assertNull(world.raycast(from, to))
        assertNull(world.raycastClosest(from, to))
        assertNull(world.shapeCast(probe, from, to))
        assertTrue(world.raycastAll(from, to).isEmpty())
        world.setPassable(obstacle, false)
        assertNotNull(world.raycast(from, to))
    }
}
