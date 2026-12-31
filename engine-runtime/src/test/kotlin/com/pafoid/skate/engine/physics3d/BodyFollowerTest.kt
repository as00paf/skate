package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.physics3d.CharacterScenes.DT
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class BodyFollowerTest {

    /** As a hand on a ledge: asked once in a while, several steps apart. */
    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun APointOnABodyThatMovesAndTurns_StaysOnIt(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend)
        try {
            val body = world.createRigidBody(ColliderShape.Box(Vector3f(1f)), 10f)
            body.gravityScale = 0f
            body.linearVelocity = Vector3f(1f, 0.5f, 0f)
            body.angularVelocity = Vector3f(0f, 2f, 0f)
            val point = Vector3f(1f, 1f, 0f)
            val follower = BodyFollower().apply { follow(body) }
            repeat(20) {
                repeat(3) { world.step(DT) }
                point.add(follower.displacement(point, Vector3f()))
            }
            val arm = body.getRotation(Quaternionf()).transform(Vector3f(1f, 1f, 0f))
            val expected = arm.add(body.getLocation(Vector3f()))
            assertEquals(0f, point.distance(expected), 1e-3f)
            assertEquals(0f, follower.displacement(point, Vector3f()).length(), 1e-6f, "nothing moved since")
        } finally {
            world.destroy()
        }
    }
}
