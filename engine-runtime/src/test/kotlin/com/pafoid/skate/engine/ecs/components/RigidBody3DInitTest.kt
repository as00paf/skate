package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class RigidBody3DInitTest {

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun RigidBody_InitializedOrResetWithItsBodyInTheWorld_StillTips(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend)
        try {
            val body = RigidBody3D(1f)
            val crate = GameObject("Crate").addComponent(Transform()).addComponent(body)
                .addComponent(BoxCollider3D(Vector3f(0.5f)))
            world.add(crate)
            for (prepare in listOf({ body.init(crate) }, { body.reset() })) {
                prepare()
                body.applyTorqueImpulse(Vector3f(1f, 0f, 1f))
                world.step(1f / 60f)
                val spin = body.angularVelocity
                assertTrue(spin.x > 0.5f && spin.z > 0.5f, "$backend: $spin")
            }
        } finally {
            world.destroy()
        }
    }
}
