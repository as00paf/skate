package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsHit
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class StaticCeilingsTest {

    private fun rise(type: BodyType, normal: Vector3f, fraction: Float = 0.5f): Float? =
        rise(PhysicsHit(GameObject("Hit").addComponent(RigidBody3D(1f, type)), Vector3f(), normal, fraction))

    private fun rise(hit: PhysicsHit): Float? {
        val queries = object : GroundQueries {
            override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) = null

            override fun sphereCast(
                radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?,
            ) = hit
        }
        return StaticCeilings(queries).cast(Vector3f(), Vector3f(0f, 1f, 0f), 0.25f, null)
    }

    @Test
    fun StaticCeilings_AFlatRoof_IsMetWhereTheSphereTouchesIt() {
        assertEquals(0.5f, rise(BodyType.Static, Vector3f(0f, -1f, 0f)))
    }

    @Test
    fun StaticCeilings_TheEdgeOfARoof_CountsAtItsUnderside() {
        assertEquals(0.45f, rise(BodyType.Static, Vector3f(0f, -0.8f, 0.6f)) ?: Float.NaN, 1e-5f)
    }

    @Test
    fun StaticCeilings_ARampBesideTheFeet_AndACarriedBoard_AreNoCeilings() {
        assertNull(rise(BodyType.Static, Vector3f(0f, 0.7f, 0.7f)))
        assertNull(rise(BodyType.Static, Vector3f(0f, 0f, 1f)))
        assertNull(rise(BodyType.Dynamic, Vector3f(0f, -1f, 0f)))
    }

    @Test
    fun StaticCeilings_ARagdollBoneOverhead_IsNoCeiling() {
        val bone = mockk<IRigidBodyHandle>()
        assertNull(rise(PhysicsHit(GameObject("Ragdoll"), Vector3f(), Vector3f(0f, -1f, 0f), 0.5f, bone)))
    }
}
