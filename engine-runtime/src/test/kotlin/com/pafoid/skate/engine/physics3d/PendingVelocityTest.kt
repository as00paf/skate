package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.CharacterScenes.DT
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/** A velocity set before the body exists (spawn and throw on the same frame) is kept until creation. */
class PendingVelocityTest {
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun world(backend: PhysicsBackend) = PhysicsBackends.create(backend).also { worlds += it }

    /** A weightless ball, so only the thrown velocity moves it. */
    private fun ball(): GameObject = GameObject("Snowball").apply {
        addComponent(Transform(Vector3f(0f, 10f, 0f)))
        addComponent(RigidBody3D(1f).also { it.gravityScale = 0f })
        addComponent(BoxCollider3D(Vector3f(0.25f)))
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun AVelocitySetBeforeTheBodyExists_MovesItAfterTheFirstStep(backend: PhysicsBackend) {
        val world = world(backend)
        val go = ball()
        val rb = go.requireComponent<RigidBody3D>()
        rb.linearVelocity = Vector3f(6f, 0f, 0f)
        rb.angularVelocity = Vector3f(0f, 2f, 0f)

        world.add(go)
        world.step(DT)

        val body = rb.rawBody.orFail()
        assertEquals(6f, body.linearVelocity.x, 0.05f, "kept the thrown speed")
        assertEquals(2f, body.angularVelocity.y, 0.05f, "kept the spin")
        assertEquals(6f * DT, body.getLocation(Vector3f()).x, 0.02f, "moved one step at that speed")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun TheStoredVelocity_IsAppliedOnce_NotToALaterRebuild(backend: PhysicsBackend) {
        val world = world(backend)
        val go = ball()
        val rb = go.requireComponent<RigidBody3D>()
        rb.linearVelocity = Vector3f(6f, 0f, 0f)
        world.add(go)
        rb.linearVelocity = Vector3f()

        world.remove(go)
        world.add(go)
        world.step(DT)
        assertEquals(0f, rb.rawBody.orFail().linearVelocity.x, 1e-3f, "a rebuilt body does not replay the old throw")
    }

    @Test
    fun BeforeCreation_TheVelocityReadsBack_AndResetDropsIt() {
        val rb = ball().requireComponent<RigidBody3D>()
        rb.linearVelocity = Vector3f(1f, 2f, 3f)
        assertEquals(Vector3f(1f, 2f, 3f), rb.linearVelocity, "a script reads back what it set")

        rb.reset()
        assertEquals(Vector3f(), rb.linearVelocity, "reset: the body starts at rest")
        assertEquals(Vector3f(), rb.angularVelocity)
    }
}
