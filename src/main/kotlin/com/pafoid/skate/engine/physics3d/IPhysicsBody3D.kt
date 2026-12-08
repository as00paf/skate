package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import org.joml.Quaternionf
import org.joml.Vector3f

interface IPhysicsBody3D {
    var linearVelocity: Vector3f
    var angularVelocity: Vector3f
    fun applyCentralForce(force: Vector3f)
    fun applyImpulse(impulse: Vector3f)
    fun applyTorqueImpulse(torque: Vector3f)
    fun applyForce(force: Vector3f, relPos: Vector3f)
    fun getVelocityInPoint(worldPos: Vector3f): Vector3f
    fun setRotation(rotation: Quaternionf)
    fun getRotation(): Quaternionf
    fun getWorldPosition(): Vector3f
}

/**
 * The backend body a query's `excludeBody` stands for: a `RigidBody3D`'s body, or the body rays see for a
 * `CharacterBody3D` (PHY-19e: Jolt's inner body or the fallback capsule).
 */
internal fun IPhysicsBody3D?.queryBody(): IRigidBodyHandle? = when (this) {
    is RigidBody3D -> rawBody
    is CharacterBody3D -> rawCharacter?.body
    else -> null
}
