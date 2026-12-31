package com.pafoid.skate.engine.physics3d

import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs

private val BODY_ORIGIN: Vector3fc = Vector3f()

/** Backend-agnostic handle to a rigid body living inside an [IPhysics3D] world. */
interface IRigidBodyHandle {
    val mass: Float
    val linearDamping: Float
    val angularDamping: Float
    var friction: Float
    var restitution: Float

    var collisionLayer: Int

    var collisionMask: Int

    /** Triggers detect overlaps but never produce a collision response. */
    var isTrigger: Boolean

    /** Contacts with it take friction and rolling resistance from [IPhysics3D.contactSurfaces] (terrain chunks). */
    var usesContactSurfaces: Boolean
        get() = false
        set(@Suppress("UNUSED_PARAMETER") value) {}

    /** Negative pulls the body up. Test fakes keep 1. */
    var gravityScale: Float
        get() = 1f
        set(@Suppress("UNUSED_PARAMETER") value) {}

    /** The body-space centre of mass the body was built with (`RigidBody3D.centerOfMass`); zero when none was set. */
    val centerOfMass: Vector3fc get() = BODY_ORIGIN

    /** Enables swept (continuous) collision detection so fast bodies do not tunnel through thin geometry. */
    fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float)
    var isKinematic: Boolean

    /** False for a body that only goes where it is placed: its velocities say nothing about the next step. */
    val movesByVelocity: Boolean get() = true
    var linearVelocity: Vector3f
    var angularVelocity: Vector3f
    fun setDamping(linear: Float, angular: Float)
    fun setAngularFactor(factor: Vector3f)
    fun applyCentralForce(force: Vector3f)
    fun applyImpulse(impulse: Vector3f, relPos: Vector3f)
    fun applyTorqueImpulse(torque: Vector3f)

    /**
     * For the vehicle solver. The default, for backends without rotational dynamics, is the inverse mass on the
     * diagonal.
     */
    fun getInverseInertiaWorld(out: Matrix3f): Matrix3f {
        val inverseMass = if (mass > 0f && !isKinematic) 1f / mass else 0f
        return out.scaling(inverseMass)
    }
    fun applyForce(force: Vector3f, relPos: Vector3f)

    /**
     * A force through the centre of mass and a torque for this step, the sum of many [applyForce] calls in one: a
     * native backend crosses into native code once instead of once per force. The default applies the torque as a
     * couple of two opposite forces.
     */
    fun applyForceAndTorque(force: Vector3f, torque: Vector3f) {
        applyCentralForce(force)
        val length = torque.length()
        if (length <= 0f || !length.isFinite()) return
        val arm = Vector3f(torque)
        if (abs(torque.x) < abs(torque.y)) arm.cross(1f, 0f, 0f) else arm.cross(0f, 1f, 0f)
        arm.normalize()
        val half = Vector3f(torque).cross(arm).mul(0.5f)
        applyForce(half, arm)
        applyForce(half.negate(), arm.negate())
    }

    /** A sleeping body is simulated again, for when what it rests on moved away. */
    fun wake() {}

    fun getLocation(out: Vector3f): Vector3f
    fun setLocation(location: Vector3f)
    fun getRotation(out: Quaternionf): Quaternionf
    fun setRotation(rotation: Quaternionf)
}

/** World position of [IRigidBodyHandle.centerOfMass]: the point velocities and lever arms are measured from. */
fun IRigidBodyHandle.getCenterOfMassLocation(out: Vector3f): Vector3f {
    getLocation(out)
    val center = centerOfMass
    if (center.lengthSquared() == 0f) return out
    return out.add(getRotation(Quaternionf()).transform(Vector3f(center)))
}
