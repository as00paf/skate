package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.SwitchOffs
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.LayerMask
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.water.BuoyancyMode
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc

private val ZERO: Vector3fc = Vector3f()

@Serializable
open class RigidBody3D(
    @field:Range(min = 0.0, step = 0.1) var mass: Float = 1.0f,
    var bodyType: BodyType = BodyType.Dynamic,
    var useCCD: Boolean = false
) : Component(), IPhysicsBody3D {

    @field:Range(min = 0.0, step = 0.01)
    var friction: Float = 0.5f
        set(value) {
            field = value
            rawBody?.friction = value
        }

    /** Bounciness in [0, 1]; 0 absorbs all impact energy. */
    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var restitution: Float = 0.0f
        set(value) {
            field = value
            rawBody?.restitution = value
        }

    @field:LayerMask(single = true)
    var collisionLayer: Int = 1
        set(value) {
            field = value
            rawBody?.collisionLayer = value
            applyCollisionMask()
        }

    /** The project's layer matrix narrows it further ([effectiveCollisionMask]). */
    @field:LayerMask
    var collisionMask: Int = ALL_LAYERS
        set(value) {
            field = value
            applyCollisionMask()
        }

    /** [collisionMask] narrowed by the project's collision layer matrix: the mask the backend filters with. */
    fun effectiveCollisionMask(table: CollisionLayerTable = Physics3DFactory.collisionLayers): Int =
        table.effectiveMask(collisionLayer, collisionMask)

    /** Hands the backend body the current [effectiveCollisionMask]; called when the layer matrix changes. */
    fun applyCollisionMask(table: CollisionLayerTable = Physics3DFactory.collisionLayers) {
        rawBody?.collisionMask = effectiveCollisionMask(table)
    }

    /** Triggers report overlaps through trigger events and never push other bodies. */
    var isTrigger: Boolean = false
        set(value) {
            field = value
            rawBody?.isTrigger = value
        }

    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var linearDamping: Float = 0.0f
        set(value) {
            field = value
            rawBody?.setDamping(value, angularDamping)
        }

    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var angularDamping: Float = 0.0f
        set(value) {
            field = value
            rawBody?.setDamping(linearDamping, value)
        }

    /** How water treats this body: buoyancy and drag, events only, or nothing. */
    var buoyancy: BuoyancyMode = BuoyancyMode.AUTO

    /** 0 for a swimmer, negative pulls it up. Takes effect at once, in Play too. */
    @field:Range(min = -2.0, max = 4.0, step = 0.05)
    var gravityScale: Float = 1f
        set(value) {
            field = value
            rawBody?.gravityScale = value
        }

    /**
     * Where the body balances, in metres from its origin along its own axes, not stretched by the Transform's
     * scale. Zero, the default, leaves it to the backend: the origin on Bullet, the middle of the colliders on
     * Jolt. Dynamic bodies only. Read when the body is built: an edit counts from Play start, or from the next
     * teleport. On Bullet a body with one loses its sweep for [useCCD].
     */
    @Contextual
    val centerOfMass: Vector3f = Vector3f()

    /**
     * The backend body; a new one (added or rebuilt by the world) gets this component's [gravityScale] and any
     * velocity set before it existed (a script spawning and throwing an object on the same frame). A walking
     * character's body, one with a [GroundStateComponent], is never turned by contacts or torques: it stays upright
     * and faces where gameplay's [setRotation] points it.
     */
    @Transient
    var rawBody: IRigidBodyHandle? = null
        set(value) {
            field = value
            if (value == null) return
            if (value.gravityScale != gravityScale) value.gravityScale = gravityScale
            if (gameObject?.getComponent<GroundStateComponent>() != null) value.setAngularFactor(Vector3f())
            pendingLinearVelocity?.let { value.linearVelocity = it }
            pendingAngularVelocity?.let { value.angularVelocity = it }
            clearPendingVelocity()
        }

    /** Velocities set while [rawBody] is null, applied when the body is created. */
    @Transient
    private var pendingLinearVelocity: Vector3f? = null

    @Transient
    private var pendingAngularVelocity: Vector3f? = null

    @Transient
    private var linearVelocitySetAt = 0L

    @Transient
    private var angularVelocitySetAt = 0L

    /** Runs [remove], which drops [rawBody], and keeps the velocities set since [switchedOffAt] for the next body. */
    internal fun replaceBody(switchedOffAt: Long, remove: () -> Unit) {
        val linear = if (linearVelocitySetAt >= switchedOffAt) linearVelocity else null
        val angular = if (angularVelocitySetAt >= switchedOffAt) angularVelocity else null
        remove()
        linear?.let { linearVelocity = it }
        angular?.let { angularVelocity = it }
    }

    private fun clearPendingVelocity() {
        pendingLinearVelocity = null
        pendingAngularVelocity = null
    }

    @Transient
    private val position: Vector3f = Vector3f()
    @Transient
    private val rotation: Quaternionf = Quaternionf()
    @Transient
    private val centerOffset: Vector3f = Vector3f()

    override var linearVelocity: Vector3f
        get() = rawBody?.linearVelocity ?: Vector3f(pendingLinearVelocity ?: ZERO)
        set(value) {
            val body = rawBody
            if (body != null) body.linearVelocity = value else pendingLinearVelocity = Vector3f(value)
            linearVelocitySetAt = SwitchOffs.latest
        }

    override var angularVelocity: Vector3f
        get() = rawBody?.angularVelocity ?: Vector3f(pendingAngularVelocity ?: ZERO)
        set(value) {
            val body = rawBody
            if (body != null) body.angularVelocity = value else pendingAngularVelocity = Vector3f(value)
            angularVelocitySetAt = SwitchOffs.latest
        }

    override fun reset() {
        super.reset()
        val transform = gameObject?.getComponent<Transform>()
        position.set(transform?.translation ?: Vector3f())
        transform?.let { rotation.set(it.orientation) } ?: rotation.identity()
        rawBody?.setDamping(linearDamping, angularDamping)
        rawBody?.gravityScale = gravityScale
        clearPendingVelocity()
        rawBody?.linearVelocity = Vector3f()
        rawBody?.angularVelocity = Vector3f()

        rawBody?.setLocation(position)
        rawBody?.setRotation(rotation)
    }

    override fun applyCentralForce(force: Vector3f) {
        rawBody?.applyCentralForce(force)
    }

    override fun applyImpulse(impulse: Vector3f) {
        rawBody?.applyImpulse(impulse, centerOffset)
    }

    override fun applyTorqueImpulse(torque: Vector3f) {
        rawBody?.applyTorqueImpulse(torque)
    }

    override fun applyForce(force: Vector3f, relPos: Vector3f) {
        rawBody?.applyForce(force, relPos)
    }

    override fun getVelocityInPoint(worldPos: Vector3f): Vector3f {
        val transform = gameObject?.getComponent<Transform>() ?: return Vector3f()
        val relPos = Vector3f(worldPos).sub(transform.translation)
        rawBody?.let { relPos.sub(transform.orientation.transform(Vector3f(it.centerOfMass))) }
        return Vector3f(angularVelocity).cross(relPos).add(linearVelocity)
    }

    override fun getRotation(): Quaternionf {
        rawBody?.getRotation(rotation)
        return Quaternionf(rotation)
    }

    override fun setRotation(rotation: Quaternionf) {
        rawBody?.setRotation(rotation)
    }

    override fun getWorldPosition(): Vector3f {
        rawBody?.getLocation(position)
        return Vector3f(position)
    }
}
