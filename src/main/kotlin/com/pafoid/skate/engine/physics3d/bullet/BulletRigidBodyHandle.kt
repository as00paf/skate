package com.pafoid.skate.engine.physics3d.bullet

import com.jme3.bullet.objects.PhysicsRigidBody
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * [IRigidBodyHandle] over one Bullet body. [world] tracks bodies with a [gravityScale] other than 1 so they follow later
 * world gravity changes; without it (standalone use) the scale is applied against the body's space when it has one.
 */
class BulletRigidBodyHandle(val body: PhysicsRigidBody, private val world: BulletPhysics3D? = null) : IRigidBodyHandle {
    private val tempVec = JmeVector3f()
    private val tempQuat = com.jme3.math.Quaternion()

    override val mass: Float get() = body.mass
    override val linearDamping: Float get() = body.linearDamping
    override val angularDamping: Float get() = body.angularDamping
    override var friction: Float
        get() = body.friction
        set(value) { body.friction = value }
    override var restitution: Float
        get() = body.restitution
        set(value) { body.restitution = value }
    override var collisionLayer: Int
        get() = body.collisionGroup
        set(value) { body.collisionGroup = value }
    override var collisionMask: Int
        get() = body.collideWithGroups
        set(value) { body.collideWithGroups = value }
    /** Marked through the body's user object, which the world's contact callback can read (PHY-46). */
    override var usesContactSurfaces: Boolean
        get() = body.userObject === BulletSurfaceBody
        set(value) {
            if (value) body.userObject = BulletSurfaceBody else if (body.userObject === BulletSurfaceBody) body.userObject = null
        }
    private var kinematicBeforeTrigger = false
    override var isTrigger: Boolean
        get() = !body.isContactResponse
        // Kinematic bodies never deactivate; Bullet skips overlap tests between two inactive bodies
        set(value) {
            if (value == isTrigger) return
            body.isContactResponse = !value
            if (value) kinematicBeforeTrigger = body.isKinematic
            body.isKinematic = value || kinematicBeforeTrigger
        }
    /**
     * Bullet gives each body its own gravity, which the space overwrites on add unless protected: a scaled body is
     * protected and gets the world gravity × scale; scale 1 hands the body back to the space's gravity.
     */
    override var gravityScale: Float = 1f
        set(value) {
            if (field == value) return
            field = value
            world?.trackGravityScale(this, value != 1f)
            applyGravity(world?.getGravityJme() ?: (body.collisionSpace as? com.jme3.bullet.PhysicsSpace)?.getGravity(null))
        }

    /** Sets the body's gravity from the world's [gravity] and [gravityScale] (null: not in a space yet). */
    internal fun applyGravity(gravity: JmeVector3f?) {
        if (gravity == null) return
        body.setProtectGravity(gravityScale != 1f)
        body.setGravity(JmeVector3f(gravity).multLocal(gravityScale))
        if (body.mass > 0f) body.activate()
    }

    override var isKinematic: Boolean
        get() = body.isKinematic
        set(value) { body.isKinematic = value }
    override var linearVelocity: Vector3f
        get() = body.getLinearVelocity(null).toVector3f()
        set(value) { body.setLinearVelocity(value.toJme()) }
    override var angularVelocity: Vector3f
        get() = body.getAngularVelocity(null).toVector3f()
        set(value) { body.setAngularVelocity(value.toJme()) }

    override fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float) {
        body.ccdMotionThreshold = motionThreshold
        body.ccdSweptSphereRadius = sweptRadius
    }

    override fun setDamping(linear: Float, angular: Float) = body.setDamping(linear, angular)
    override fun setAngularFactor(factor: Vector3f) = body.setAngularFactor(factor.toJme())
    override fun applyCentralForce(force: Vector3f) = body.applyCentralForce(force.toJme())
    // Applying a force or impulse wakes a sleeping body, otherwise a resting vehicle would ignore input
    override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) {
        body.activate()
        body.applyImpulse(impulse.toJme(), relPos.toJme())
    }

    override fun getInverseInertiaWorld(out: Matrix3f): Matrix3f {
        if (body.mass <= 0f || body.isKinematic) return out.zero()
        val m = body.getInverseInertiaWorld(null)
        // jme's get takes (row, column); JOML's set takes columns
        return out.set(
            m.get(0, 0), m.get(1, 0), m.get(2, 0),
            m.get(0, 1), m.get(1, 1), m.get(2, 1),
            m.get(0, 2), m.get(1, 2), m.get(2, 2),
        )
    }

    override fun applyTorqueImpulse(torque: Vector3f) {
        body.activate()
        body.applyTorqueImpulse(torque.toJme())
    }

    override fun applyForce(force: Vector3f, relPos: Vector3f) {
        body.activate()
        body.applyForce(force.toJme(), relPos.toJme())
    }

    override fun getLocation(out: Vector3f): Vector3f {
        val l = body.getPhysicsLocation(tempVec)
        return out.set(l.x, l.y, l.z)
    }

    override fun setLocation(location: Vector3f) {
        body.setPhysicsLocation(location.toJme())
        refreshBounds()
    }

    override fun getRotation(out: Quaternionf): Quaternionf {
        val r = body.getPhysicsRotation(tempQuat)
        return out.set(r.x, r.y, r.z, r.w)
    }

    override fun setRotation(rotation: Quaternionf) {
        body.setPhysicsRotation(rotation.toQuaternion())
        refreshBounds()
    }

    /**
     * Bullet refreshes a static body's broadphase bounds only in a step, so rays and shape queries would miss a static
     * body placed or moved outside one (terrain and scatter colliders in edit mode, PHY-57). Re-inserting it recomputes
     * them, as `BulletPhysics3D.teleport` does for scene bodies; bodies held by joints wait for the next step.
     */
    private fun refreshBounds() {
        if (!body.isStatic || !body.isInWorld || body.countJoints() != 0) return
        val space = body.collisionSpace as? com.jme3.bullet.PhysicsSpace ?: return
        space.remove(body)
        space.add(body)
    }
}
