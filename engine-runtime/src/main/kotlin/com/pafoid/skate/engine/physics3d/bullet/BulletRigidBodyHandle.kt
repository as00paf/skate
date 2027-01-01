package com.pafoid.skate.engine.physics3d.bullet

import com.jme3.bullet.objects.PhysicsRigidBody
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.advancePose
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc

/**
 * [world] tracks bodies with a [gravityScale] other than 1 so they follow later world gravity changes. Bullet's body
 * position is its centre of mass: a body built with a [centerOfMass] has its shapes shifted the other way, and this
 * handle converts, so its location stays the body's origin.
 *
 * Bullet does not move a kinematic body by its velocity and refuses to tell it, so [driven] bodies (built kinematic)
 * keep theirs here and [world] places them before each step, as Jolt does.
 */
class BulletRigidBodyHandle(
    val body: PhysicsRigidBody,
    private val world: BulletPhysics3D? = null,
    centerOfMass: Vector3fc = Vector3f(),
    private val driven: Boolean = false,
) : IRigidBodyHandle {
    private val driveLinear = Vector3f()
    private val driveAngular = Vector3f()
    private val isDriven: Boolean get() = driven && body.isKinematic
    override val centerOfMass: Vector3fc = Vector3f(centerOfMass)
    private val centered = centerOfMass.lengthSquared() == 0f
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
        set(value) {
            val gains = value and body.collideWithGroups.inv() != 0
            body.collideWithGroups = value
            if (gains) world?.refilter(body)
        }

    /** Marked through the body's user object, which the world's contact callback can read. */
    override var usesContactSurfaces: Boolean
        get() = body.userObject === BulletSurfaceBody
        set(value) {
            if (value) body.userObject = BulletSurfaceBody else if (body.userObject === BulletSurfaceBody) body.userObject = null
        }
    private var kinematicBeforeTrigger = false
    override var isTrigger: Boolean
        get() = !body.isContactResponse
        set(value) {
            if (value == isTrigger) return
            body.isContactResponse = !value
            if (value) kinematicBeforeTrigger = body.isKinematic
            body.isKinematic = value || kinematicBeforeTrigger
        }
    /**
     * The space overwrites a body's gravity on add unless it is protected; scale 1 hands the body back to the space.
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
    override val movesByVelocity: Boolean get() = driven || !body.isKinematic
    override var linearVelocity: Vector3f
        get() = if (isDriven) Vector3f(driveLinear) else body.getLinearVelocity(null).toVector3f()
        set(value) = if (isDriven) drive(driveLinear, value) else body.setLinearVelocity(value.toJme())
    override var angularVelocity: Vector3f
        get() = if (isDriven) Vector3f(driveAngular) else body.getAngularVelocity(null).toVector3f()
        set(value) = if (isDriven) drive(driveAngular, value) else body.setAngularVelocity(value.toJme())

    private fun drive(velocity: Vector3f, value: Vector3f) {
        velocity.set(value)
        world?.trackDriven(this, driveLinear.lengthSquared() > 0f || driveAngular.lengthSquared() > 0f)
    }

    /** Before a step: goes where its velocity takes it in [dt] seconds. */
    internal fun driveAhead(dt: Float) {
        if (!isDriven) return
        val location = getLocation(Vector3f())
        val rotation = getRotation(Quaternionf())
        advancePose(location, rotation, dt)
        setRotation(rotation)
        setLocation(location)
    }

    override fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float) {
        body.ccdMotionThreshold = motionThreshold
        body.ccdSweptSphereRadius = sweptRadius
    }

    override fun wake() = body.activate(true)

    override fun setDamping(linear: Float, angular: Float) = body.setDamping(linear, angular)
    override fun setAngularFactor(factor: Vector3f) = body.setAngularFactor(factor.toJme())
    override fun applyCentralForce(force: Vector3f) = body.applyCentralForce(force.toJme())
    override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) {
        body.activate()
        body.applyImpulse(impulse.toJme(), relPos.toJme())
    }

    override fun getInverseInertiaWorld(out: Matrix3f): Matrix3f {
        if (body.mass <= 0f || body.isKinematic) return out.zero()
        val m = body.getInverseInertiaWorld(null)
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

    /** Bullet's own split of [applyForce]: a central force plus the torque, so the sum is exact. */
    override fun applyForceAndTorque(force: Vector3f, torque: Vector3f) {
        body.activate()
        body.applyCentralForce(tempVec.set(force.x, force.y, force.z))
        body.applyTorque(tempVec.set(torque.x, torque.y, torque.z))
    }

    override fun getLocation(out: Vector3f): Vector3f {
        val l = body.getPhysicsLocation(tempVec)
        out.set(l.x, l.y, l.z)
        return if (centered) out else out.sub(leverArm(getRotation(Quaternionf())))
    }

    override fun setLocation(location: Vector3f) {
        beforeMove()
        if (body.isKinematic) rememberStart()
        val at = if (centered) location else leverArm(getRotation(Quaternionf())).add(location)
        body.setPhysicsLocation(at.toJme())
        refreshBounds()
    }

    private fun beforeMove() {
        if (body.userObject is BulletBodyPart && body.isKinematic) world?.partBounds?.beforeMove(this)
    }

    private fun leverArm(rotation: Quaternionf): Vector3f = rotation.transform(Vector3f(centerOfMass))

    override fun getRotation(out: Quaternionf): Quaternionf {
        val r = body.getPhysicsRotation(tempQuat)
        return out.set(r.x, r.y, r.z, r.w)
    }

    override fun setRotation(rotation: Quaternionf) {
        beforeMove()
        val origin = if (centered) null else getLocation(Vector3f())
        body.setPhysicsRotation(rotation.toQuaternion())
        origin?.let { body.setPhysicsLocation(it.add(leverArm(rotation)).toJme()) }
        if (body.isKinematic) restoreMotion()
        refreshBounds()
    }

    private val stepStart = JmeVector3f()
    private var startedAt = -1L

    private fun rememberStart() {
        val step = world?.steps ?: return
        if (startedAt == step) return
        startedAt = step
        body.getPhysicsLocation(stepStart)
    }

    /**
     * Bullet measures a kinematic body's velocity from the pose before the last setter, so a rotation set after the
     * location would make the body push what it touches as if it had only turned.
     */
    private fun restoreMotion() {
        if (world == null || startedAt != world.steps) return
        val now = body.getPhysicsLocation(JmeVector3f())
        body.setPhysicsLocation(stepStart)
        body.setPhysicsLocation(now)
    }

    /**
     * Bullet refreshes static bounds only in a step, so queries would miss a static body moved outside one;
     * re-inserting fixes it.
     */
    private fun refreshBounds() {
        if (!body.isStatic || !body.isInWorld || body.countJoints() != 0) return
        val space = body.collisionSpace as? com.jme3.bullet.PhysicsSpace ?: return
        space.remove(body)
        space.add(body)
    }
}
