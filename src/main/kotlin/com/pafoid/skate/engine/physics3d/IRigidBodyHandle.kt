package com.pafoid.skate.engine.physics3d

import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f

/** Backend-agnostic handle to a rigid body living inside an [IPhysics3D] world. */
interface IRigidBodyHandle {
    val mass: Float
    val linearDamping: Float
    val angularDamping: Float
    var friction: Float
    var restitution: Float

    /** Bit flags identifying the layers this body lives on. */
    var collisionLayer: Int

    /** Bit flags of the layers this body collides with. */
    var collisionMask: Int

    /** Triggers detect overlaps but never produce a collision response. */
    var isTrigger: Boolean

    /**
     * True for bodies whose friction varies over their surface (terrain chunks, PHY-46): contacts with them take
     * friction and rolling resistance from [IPhysics3D.contactSurfaces]. Backends without support ignore it.
     */
    var usesContactSurfaces: Boolean
        get() = false
        set(@Suppress("UNUSED_PARAMETER") value) {}

    /**
     * Multiplies the world's gravity on this body (PHY-60, GPL-29 §4.4): 1 normal, 0 none, negative pulls it up. Applied
     * at once; Bullet, Jolt and Simple support it, other handles (test fakes) keep 1.
     */
    var gravityScale: Float
        get() = 1f
        set(@Suppress("UNUSED_PARAMETER") value) {}

    /** Enables swept (continuous) collision detection so fast bodies do not tunnel through thin geometry. */
    fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float)
    var isKinematic: Boolean
    var linearVelocity: Vector3f
    var angularVelocity: Vector3f
    fun setDamping(linear: Float, angular: Float)
    fun setAngularFactor(factor: Vector3f)
    fun applyCentralForce(force: Vector3f)
    fun applyImpulse(impulse: Vector3f, relPos: Vector3f)
    fun applyTorqueImpulse(torque: Vector3f)

    /**
     * The body's inverse inertia tensor in world space (PHY-19c: the vehicle solver predicts how its impulses turn the
     * chassis). Zero for static and kinematic bodies. The default, for backends without rotational dynamics, is the
     * inverse mass on the diagonal, which is what [applyTorqueImpulse] then does.
     */
    fun getInverseInertiaWorld(out: Matrix3f): Matrix3f {
        val inverseMass = if (mass > 0f && !isKinematic) 1f / mass else 0f
        return out.scaling(inverseMass)
    }
    fun applyForce(force: Vector3f, relPos: Vector3f)
    fun getLocation(out: Vector3f): Vector3f
    fun setLocation(location: Vector3f)
    fun getRotation(out: Quaternionf): Quaternionf
    fun setRotation(rotation: Quaternionf)
}
