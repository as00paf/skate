package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.Body
import com.github.stephengold.joltjni.BodyInterface
import com.github.stephengold.joltjni.Quat
import com.github.stephengold.joltjni.RVec3
import com.github.stephengold.joltjni.enumerate.EActivation
import com.github.stephengold.joltjni.enumerate.EMotionQuality
import com.github.stephengold.joltjni.enumerate.EMotionType
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.BodyDescription
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.ShapePart
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc

/**
 * Positions are the body **origin**, not its centre of mass, so Transform sync matches Bullet. Stepping thread only.
 */
internal class JoltRigidBodyHandle(
    private val bodies: BodyInterface,
    private val layers: JoltLayers,
    val body: Body,
    /** What the body was built from. */
    description: BodyDescription,
    /** Owning GameObject, or null for standalone bodies (ragdoll bones, joint anchors). */
    val gameObject: GameObject?,
) : IRigidBodyHandle {
    val motionType: BodyType = description.motionType
    override val mass: Float = description.mass
    override val centerOfMass: Vector3fc = description.centerOfMass

    /** Transform scale baked into the body's shape. */
    val scale: Vector3f = description.scale

    /** Debug wireframe edges per part index, built on first draw. */
    internal val debugEdges = HashMap<Int, FloatArray>()

    /**
     * The collider shapes for debug drawing (empty means the default unit box); a character's inner body swaps them
     * when it crouches.
     */
    var parts: List<ShapePart> = description.parts
        set(value) {
            field = value
            debugEdges.clear()
        }

    /**
     * Jolt owns this body and the character reports its own trigger overlaps, so the contact listener skips its
     * triggers.
     */
    var isCharacterInner = false

    /** Set by [JoltPhysics3D.attachPart]; read by the contact listener on Jolt's worker threads. */
    @Volatile
    var partOf: GameObject? = null

    /** Set by [JoltPhysics3D.setPassable]; read by the contact listener on Jolt's worker threads. */
    @Volatile
    var passable: Boolean = false

    /** What queries report for this body. */
    val reportedObject: GameObject? get() = gameObject ?: partOf

    /** This body when it is a part, for `PhysicsHit.part`. */
    val asPart: JoltRigidBodyHandle? get() = takeIf { partOf != null }

    val id: Int = body.id

    private val tempR = RVec3()
    private val tempQ = Quat()
    private var allowedDofs = JoltConversions.ALL_DOFS

    override var linearDamping: Float = description.linearDamping
        private set
    override var angularDamping: Float = description.angularDamping
        private set

    override var friction: Float
        get() = bodies.getFriction(id)
        set(value) = bodies.setFriction(id, value)

    /** Jolt's per-body `GravityFactor`; static bodies have no motion properties and keep 1. */
    override var gravityScale: Float
        get() = if (motionType == BodyType.Static) 1f else bodies.getGravityFactor(id)
        set(value) {
            if (motionType == BodyType.Static) return
            bodies.setGravityFactor(id, value)
            if (motionType == BodyType.Dynamic) bodies.activateBody(id)
        }

    /** Read by the contact listener on Jolt's worker threads. */
    @Volatile
    override var usesContactSurfaces: Boolean = false

    override var restitution: Float
        get() = bodies.getRestitution(id)
        set(value) = bodies.setRestitution(id, value)

    override var collisionLayer: Int = description.collisionLayer
        set(value) {
            field = value
            updateObjectLayer()
        }

    override var collisionMask: Int = description.collisionMask
        set(value) {
            field = value
            updateObjectLayer()
        }

    /** Whether the body was kinematic before it became a trigger (triggers are held kinematic, as in Bullet). */
    private var kinematicBeforeTrigger = motionType == BodyType.Kinematic

    /** Triggers are Jolt sensors: they report overlaps and never push other bodies. A moving trigger is held kinematic. */
    override var isTrigger: Boolean = description.isTrigger
        set(value) {
            if (value == field) return
            field = value
            bodies.setIsSensor(id, value)
            if (!body.isStatic) {
                if (value) kinematicBeforeTrigger = body.isKinematic
                isKinematic = value || kinematicBeforeTrigger
            }
            wake()
        }

    override var isKinematic: Boolean
        get() = body.isKinematic
        set(value) {
            if (body.isStatic) return
            bodies.setMotionType(id, if (value) EMotionType.Kinematic else EMotionType.Dynamic, EActivation.Activate)
        }

    override var linearVelocity: Vector3f
        get() = body.getLinearVelocity().let { Vector3f(it.x, it.y, it.z) }
        set(value) {
            if (!body.isStatic) bodies.setLinearVelocity(id, value.x, value.y, value.z)
        }

    override var angularVelocity: Vector3f
        get() = body.getAngularVelocity().let { Vector3f(it.x, it.y, it.z) }
        set(value) {
            if (!body.isStatic) bodies.setAngularVelocity(id, value.x, value.y, value.z)
        }

    /**
     * Jolt sizes the swept cast itself, so the values only switch CCD: a motion threshold of 0 (or less) turns it off
     * (Discrete), as `setCcdMotionThreshold(0)` does in Bullet; anything above turns it on (LinearCast).
     */
    override fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float) {
        if (body.isStatic) return
        val quality = if (motionThreshold > 0f) EMotionQuality.LinearCast else EMotionQuality.Discrete
        bodies.setMotionQuality(id, quality)
    }

    override fun setDamping(linear: Float, angular: Float) {
        linearDamping = linear
        angularDamping = angular
        if (body.isStatic) return
        val motion = body.motionProperties
        motion.setLinearDamping(JoltConversions.damping(linear))
        motion.setAngularDamping(JoltConversions.damping(angular))
    }

    /** A zero component locks rotation about that axis; Jolt has no partial factors, so non-zero means free. */
    override fun setAngularFactor(factor: Vector3f) {
        if (body.isStatic) return
        val dofs = JoltConversions.allowedDofs(factor)
        if (dofs == allowedDofs) return
        allowedDofs = dofs
        val massProperties = body.shape.massProperties
        massProperties.scaleToMass(if (mass > 0f) mass else 1f)
        body.motionProperties.setMassProperties(dofs, massProperties)
        massProperties.close()
    }

    override fun applyCentralForce(force: Vector3f) = bodies.addForce(id, force.x, force.y, force.z)

    override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) {
        body.getCenterOfMassPosition(tempR)
        bodies.addImpulse(id, impulse.x, impulse.y, impulse.z, tempR.xx() + relPos.x, tempR.yy() + relPos.y, tempR.zz() + relPos.z)
    }

    override fun applyTorqueImpulse(torque: Vector3f) = bodies.addAngularImpulse(id, torque.x, torque.y, torque.z)

    override fun getInverseInertiaWorld(out: Matrix3f): Matrix3f {
        if (motionType != BodyType.Dynamic || isKinematic) return out.zero()
        bodies.getInverseInertia(id).use { m ->
            out.set(
                m.getElement(0, 0), m.getElement(1, 0), m.getElement(2, 0),
                m.getElement(0, 1), m.getElement(1, 1), m.getElement(2, 1),
                m.getElement(0, 2), m.getElement(1, 2), m.getElement(2, 2),
            )
        }
        return out
    }

    override fun applyForce(force: Vector3f, relPos: Vector3f) {
        body.getCenterOfMassPosition(tempR)
        bodies.addForce(id, force.x, force.y, force.z, tempR.xx() + relPos.x, tempR.yy() + relPos.y, tempR.zz() + relPos.z)
    }

    override fun getLocation(out: Vector3f): Vector3f {
        body.getPosition(tempR)
        return out.set(tempR.x(), tempR.y(), tempR.z())
    }

    override fun setLocation(location: Vector3f) =
        bodies.setPosition(id, location.x.toDouble(), location.y.toDouble(), location.z.toDouble(), EActivation.Activate)

    override fun getRotation(out: Quaternionf): Quaternionf {
        body.getRotation(tempQ)
        return out.set(tempQ.x, tempQ.y, tempQ.z, tempQ.w)
    }

    override fun setRotation(rotation: Quaternionf) {
        body.getPosition(tempR)
        tempQ.set(rotation.x, rotation.y, rotation.z, rotation.w)
        bodies.setPositionAndRotation(id, tempR, tempQ, EActivation.Activate)
    }

    /** Moves the body to [position]/[rotation]; with [clearMotion] also clears its velocities and accumulated forces. */
    internal fun setPose(position: Vector3f, rotation: Quaternionf, clearMotion: Boolean) {
        tempR.set(position.x.toDouble(), position.y.toDouble(), position.z.toDouble())
        tempQ.set(rotation.x, rotation.y, rotation.z, rotation.w)
        bodies.setPositionAndRotation(id, tempR, tempQ, EActivation.Activate)
        if (!clearMotion || body.isStatic) return
        bodies.setLinearAndAngularVelocity(id, 0f, 0f, 0f, 0f, 0f, 0f)
        val motion = body.motionProperties
        motion.resetForce()
        motion.resetTorque()
    }

    /** A sleeping body would keep ignoring a filter change until something else woke it. */
    private fun updateObjectLayer() {
        bodies.setObjectLayer(id, layers.objectLayer(collisionLayer, collisionMask, motionType != BodyType.Static))
        wake()
    }

    internal fun wake() {
        if (!body.isStatic) bodies.activateBody(id)
    }
}
