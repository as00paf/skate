package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.LayerMask
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.water.BuoyancyMode
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.engine.utils.toRadiansF
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Quaternionf
import org.joml.Vector3f

@Serializable
open class RigidBody3D(
    var mass: Float = 1.0f,
    var bodyType: BodyType = BodyType.Dynamic,
    var useCCD: Boolean = false
) : Component(), IPhysicsBody3D {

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

    /** Layer bit flags this body belongs to. */
    @field:LayerMask
    var collisionLayer: Int = 1
        set(value) {
            field = value
            rawBody?.collisionLayer = value
            applyCollisionMask()
        }

    /**
     * Layer bit flags this body collides with; [ALL_LAYERS] collides with everything. The project's layer matrix
     * narrows it further (PHY-30, see [effectiveCollisionMask]).
     */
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

    var linearDamping: Float = 0.0f
        set(value) {
            field = value
            rawBody?.setDamping(value, angularDamping)
        }

    var angularDamping: Float = 0.0f
        set(value) {
            field = value
            rawBody?.setDamping(linearDamping, value)
        }

    /** How water treats this body: buoyancy and drag, events only, or nothing. */
    var buoyancy: BuoyancyMode = BuoyancyMode.AUTO

    /**
     * Multiplies the world's gravity on this body (PHY-60, GPL-29 §4.4): 1 normal, 0 none (a swimmer), negative pulls
     * it up. Takes effect at once, in Play too.
     */
    @field:Range(min = -2.0, max = 4.0, step = 0.05)
    var gravityScale: Float = 1f
        set(value) {
            field = value
            rawBody?.gravityScale = value
        }

    /** The backend body; a new one (added or rebuilt by the world) gets this component's [gravityScale]. */
    @Transient
    var rawBody: IRigidBodyHandle? = null
        set(value) {
            field = value
            if (value != null && value.gravityScale != gravityScale) value.gravityScale = gravityScale
        }

    @Transient
    private val position: Vector3f = Vector3f()
    @Transient
    private val rotation: Quaternionf = Quaternionf()
    @Transient
    private val centerOffset: Vector3f = Vector3f()

    override var linearVelocity: Vector3f
        get() = rawBody?.linearVelocity ?: Vector3f()
        set(value) {
            rawBody?.linearVelocity = value
        }

    override var angularVelocity: Vector3f
        get() = rawBody?.angularVelocity ?: Vector3f()
        set(value) {
            rawBody?.angularVelocity = value
        }

    override fun init(gameObject: GameObject) {
        super.init(gameObject)
        rotateAroundYOnly()
    }

    override fun reset() {
        super.reset()
        val transform = gameObject?.getComponent<Transform>()
        position.set(transform?.translation ?: Vector3f())
        transform?.rotation?.let { rotation.rotationXYZ(it.x.toRadiansF(), it.y.toRadiansF(), it.z.toRadiansF()) }
            ?: rotation.identity()
        linearDamping = 0f
        angularDamping = 0f
        gravityScale = 1f
        linearVelocity = Vector3f()
        angularVelocity = Vector3f()

        rotateAroundYOnly()
        rawBody?.setLocation(position)
        rawBody?.setRotation(rotation)
    }

    private fun rotateAroundYOnly() {
        rawBody?.setAngularFactor(Vector3f(WORLD_UP))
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
