package com.pafoid.skate.engine.physics3d

import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Buoyancy sums its per-sample forces into one [IRigidBodyHandle.applyForceAndTorque] call per body. */
class ForceAndTorqueTest {
    private val forces = listOf(
        Vector3f(0f, 30f, 0f) to Vector3f(0.5f, -0.5f, 0.5f),
        Vector3f(2f, 25f, -1f) to Vector3f(-0.5f, -0.5f, 0.5f),
        Vector3f(-3f, 10f, 4f) to Vector3f(0.5f, 0.5f, -0.5f),
    )

    private fun total(): Pair<Vector3f, Vector3f> {
        val force = Vector3f()
        val torque = Vector3f()
        forces.forEach { (f, r) ->
            force.add(f)
            torque.add(Vector3f(r).cross(f))
        }
        return force to torque
    }

    private fun assertVec(expected: Vector3f, actual: Vector3f, eps: Float, what: String) =
        assertTrue(expected.distance(actual) < eps, "$what: expected $expected but was $actual")

    @Test
    fun bullet_TheSummedForceAndTorque_MoveABodyAsTheSeparateForcesDo() {
        val world = PhysicsBackends.create(PhysicsBackend.BULLET).apply { setGravity(Vector3f()) }
        try {
            val separate = world.createRigidBody(ColliderShape.Box(Vector3f(0.5f)), 2f)
            separate.setLocation(Vector3f(-5f, 0f, 0f))
            val summed = world.createRigidBody(ColliderShape.Box(Vector3f(0.5f)), 2f)
            summed.setLocation(Vector3f(5f, 0f, 0f))
            val (force, torque) = total()
            repeat(3) {
                forces.forEach { (f, r) -> separate.applyForce(f, r) }
                summed.applyForceAndTorque(force, torque)
                world.step(1f / 60f)
            }

            assertTrue(separate.angularVelocity.length() > 0.5f, "the forces spin the body")
            assertVec(separate.linearVelocity, summed.linearVelocity, 1e-4f, "linear velocity")
            assertVec(separate.angularVelocity, summed.angularVelocity, 1e-4f, "angular velocity")
        } finally {
            world.destroy()
        }
    }

    /** Records what the interface's default implementation applies. */
    private class Recording(delegate: IRigidBodyHandle) : IRigidBodyHandle by delegate {
        val force = Vector3f()
        val torque = Vector3f()

        override fun applyCentralForce(force: Vector3f) {
            this.force.add(force)
        }

        override fun applyForce(force: Vector3f, relPos: Vector3f) {
            this.force.add(force)
            torque.add(Vector3f(relPos).cross(force))
        }

        override fun applyForceAndTorque(force: Vector3f, torque: Vector3f) = super.applyForceAndTorque(force, torque)
    }

    @Test
    fun theDefault_AppliesTheForceAndATorqueCoupleWithNoNetForce() {
        val (force, torque) = total()
        for (t in listOf(torque, Vector3f(3f, 0f, 0f), Vector3f(0f, -2f, 0f), Vector3f(0f, 0f, 5f))) {
            val handle = Recording(mockk(relaxed = true))
            handle.applyForceAndTorque(force, t)
            assertVec(force, handle.force, 1e-4f, "net force for torque $t")
            assertVec(t, handle.torque, 1e-4f, "torque")
        }
        val still = Recording(mockk(relaxed = true))
        still.applyForceAndTorque(force, Vector3f())
        assertEquals(Vector3f(), still.torque, "no torque, no couple")
    }
}
