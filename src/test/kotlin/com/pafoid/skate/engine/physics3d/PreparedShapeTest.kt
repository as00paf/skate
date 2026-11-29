package com.pafoid.skate.engine.physics3d

import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.util.concurrent.CompletableFuture

/** PHY-28: shapes built on a worker thread make the same bodies, on every backend. */
class PreparedShapeTest {
    companion object {
        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE
    }

    private lateinit var physics: IPhysics3D

    @AfterEach
    fun tearDown() {
        if (::physics.isInitialized) physics.destroy()
    }

    /** A 4 × 4 m field rising 1 m per metre along x. */
    private fun ramp(): ColliderShape.Heightfield {
        val n = 5
        return ColliderShape.Heightfield(n, 1f, FloatArray(n * n) { (it % n).toFloat() })
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun heightfieldPreparedOnAWorker_CollidesLikeADirectOne(backend: PhysicsBackend) {
        physics = PhysicsBackends.create(backend)
        val prepared = CompletableFuture.supplyAsync { physics.prepareShape(ramp()) }.join()
        val body = physics.createRigidBody(prepared, 0f).apply { setLocation(Vector3f(10f, 0f, 0f)) }
        physics.step(1f / 60f)

        val hit = physics.raycast(Vector3f(12.5f, 20f, 2f), Vector3f(12.5f, -20f, 2f))
        assertNotNull(hit, "$backend: no hit on the prepared heightfield")
        assertEquals(2.5f, hit!!.point.y, 0.02f, "$backend: height")
        assertTrue(prepared.isUsed)
        assertThrows(IllegalStateException::class.java) { physics.createRigidBody(prepared, 0f) }
        physics.removeRigidBody(body)
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun discardedShape_IsFreed_AndCannotBeUsed(backend: PhysicsBackend) {
        physics = PhysicsBackends.create(backend)
        val prepared = physics.prepareShape(ColliderShape.Box(Vector3f(1f)))
        prepared.discard()
        prepared.discard() // idempotent
        assertThrows(IllegalStateException::class.java) { physics.createRigidBody(prepared, 1f) }
        assertEquals(0, physics.rigidBodyCount)
    }
}
