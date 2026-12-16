package com.pafoid.skate.engine.physics3d

import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * An in-memory rigid body for system tests. It keeps its pose, velocities and gravity scale, and ignores forces,
 * impulses and material settings. Subclass it to record what a system applies.
 */
open class FakeBodyHandle(
    location: Vector3f = Vector3f(),
    yaw: Float = 0f,
    override val mass: Float = 80f,
    override var linearVelocity: Vector3f = Vector3f(),
) : IRigidBodyHandle {
    val location = Vector3f(location)
    val rotation: Quaternionf = Quaternionf().rotationY(yaw)
    override val linearDamping = 0f
    override val angularDamping = 0f
    override var friction = 0f
    override var restitution = 0f
    override var collisionLayer = 1
    override var collisionMask = -1
    override var isTrigger = false
    override var isKinematic = false
    override var angularVelocity = Vector3f()
    override var gravityScale = 1f
    override fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float) = Unit
    override fun setDamping(linear: Float, angular: Float) = Unit
    override fun setAngularFactor(factor: Vector3f) = Unit
    override fun applyCentralForce(force: Vector3f) = Unit
    override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) = Unit
    override fun applyTorqueImpulse(torque: Vector3f) = Unit
    override fun applyForce(force: Vector3f, relPos: Vector3f) = Unit
    override fun getLocation(out: Vector3f): Vector3f = out.set(location)
    override fun setLocation(location: Vector3f) { this.location.set(location) }
    override fun getRotation(out: Quaternionf): Quaternionf = out.set(rotation)
    override fun setRotation(rotation: Quaternionf) { this.rotation.set(rotation) }
}
