package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.CharacterVirtual
import com.github.stephengold.joltjni.CharacterVirtualSettings
import com.github.stephengold.joltjni.IgnoreMultipleBodiesFilter
import com.github.stephengold.joltjni.PhysicsSystem
import com.github.stephengold.joltjni.Quat
import com.github.stephengold.joltjni.RVec3
import com.github.stephengold.joltjni.ShapeFilter
import com.github.stephengold.joltjni.TempAllocator
import com.github.stephengold.joltjni.Vec3
import com.github.stephengold.joltjni.enumerate.EGroundState
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.CharacterDescription
import com.pafoid.skate.engine.physics3d.CharacterGround
import com.pafoid.skate.engine.physics3d.GroundCarry
import com.pafoid.skate.engine.physics3d.ICharacterHandle
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.SlopeHold
import com.pafoid.skate.engine.physics3d.SqueezeLimit
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc

/** What a [JoltCharacter] lives in. */
internal class JoltCharacterSpace(
    val world: IPhysics3D, val system: PhysicsSystem, val allocator: TempAllocator, val squeeze: JoltSqueeze,
)

/**
 * Its capsules are raised by their centre height, so positions are the feet. The inner kinematic body is what rays,
 * shape casts and contacts see.
 */
internal class JoltCharacter private constructor(
    space: JoltCharacterSpace,
    val owner: GameObject,
    val desc: CharacterDescription,
    val character: CharacterVirtual,
    private val capsules: JoltCapsules,
    objectLayer: Int,
) : ICharacterHandle {
    private val allocator = space.allocator
    private val others = space.squeeze
    private val broadPhaseFilter = space.system.getDefaultBroadPhaseLayerFilter(objectLayer)
    private val objectLayerFilter = space.system.getDefaultLayerFilter(objectLayer)
    private val bodyFilter = IgnoreMultipleBodiesFilter()
    private val shapeFilter = ShapeFilter()
    private val floor = JoltFloorHold(space.world, owner, desc)
    private val slope = SlopeHold(space.world, owner, desc)
    private val tempR = RVec3()
    private val tempV = Vec3()
    val carry = GroundCarry(desc.mass)
    private val scratch = Vector3f()
    private val velocity = Vector3f()
    val squeeze = SqueezeLimit()
    private var groundId = NO_BODY
    private var standing = false
    private val ground: EGroundState
        get() = if (floor.landedSteep) EGroundState.OnSteepGround else character.groundState
    private var groundBody: IRigidBodyHandle? = null

    /** The inner body's handle, set by [JoltPhysics3D] once registered. */
    var inner: JoltRigidBodyHandle? = null

    /** Trigger bodies the character overlapped after the last step (for enter / exit events). */
    val triggers = LinkedHashSet<Int>()

    /** The bodies its capsule passes through: its owner's parts (ragdoll bones) and corpses. */
    fun ignoreOnly(bodyIds: List<Int>) {
        bodyFilter.clear()
        bodyIds.forEach(bodyFilter::ignoreBody)
    }

    /** Native objects this character owns (freed by [close]). */
    val ownedNativeObjects
        get() = listOf(
            character, capsules.standing.shape, capsules.crouching.shape, broadPhaseFilter, objectLayerFilter,
            bodyFilter, shapeFilter, floor.settings,
        )

    override val body: IRigidBodyHandle? get() = inner

    override val mass: Float get() = desc.mass

    override var crouching = false
        private set

    override fun getPosition(out: Vector3f): Vector3f {
        character.getPosition(tempR)
        return out.set(tempR.xx().toFloat(), tempR.yy().toFloat(), tempR.zz().toFloat())
    }

    override fun getRotation(out: Quaternionf): Quaternionf {
        val q = character.rotation
        return out.set(q.x, q.y, q.z, q.w)
    }

    override fun setRotation(rotation: Quaternionf) {
        val q = CharacterDescription.yawOnly(rotation)
        character.setRotation(Quat(q.x, q.y, q.z, q.w))
    }

    override fun setPose(position: Vector3f, rotation: Quaternionf, clearMotion: Boolean) {
        character.setPosition(RVec3(position.x.toDouble(), position.y.toDouble(), position.z.toDouble()))
        setRotation(rotation)
        if (clearMotion) character.setLinearVelocity(0f, 0f, 0f)
        carry.reset()
    }

    override var gravityScale: Float = 1f

    override var guided by floor::guided

    override var linearVelocity: Vector3f
        get() {
            character.getLinearVelocity(tempV)
            return Vector3f(tempV.x, tempV.y, tempV.z)
        }
        set(value) = character.setLinearVelocity(value.x, value.y, value.z)

    override val groundVelocity: Vector3fc get() = carry.velocity

    override val groundState: CharacterGround
        get() = when (ground) {
            EGroundState.OnGround -> CharacterGround.ON_GROUND
            EGroundState.OnSteepGround -> CharacterGround.ON_STEEP_GROUND
            EGroundState.NotSupported -> CharacterGround.NOT_SUPPORTED
            else -> CharacterGround.IN_AIR
        }

    override fun groundNormal(out: Vector3f): Vector3f {
        if (groundState == CharacterGround.IN_AIR) return out.set(0f, 1f, 0f)
        character.getGroundNormal(tempV)
        return out.set(tempV.x, tempV.y, tempV.z)
    }

    override fun setCrouching(crouch: Boolean): Boolean {
        if (crouch == crouching) return true
        val capsule = if (crouch) capsules.crouching else capsules.standing
        val shape = capsule.shape
        if (!character.setShape(shape, MAX_PENETRATION, broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter, allocator)) {
            return false
        }
        character.setInnerBodyShape(shape)
        capsule.supports(character)
        inner?.parts = listOf(capsule.part)
        crouching = crouch
        return true
    }

    /** The capsule in use, standing on its origin (the feet). */
    val currentCapsule: JoltCapsule get() = if (crouching) capsules.crouching else capsules.standing

    val descends: Boolean get() = carry.body != null && carry.descends(getPosition(scratch))

    /**
     * As Jolt's `CharacterVirtualTest`: on the ground and not leaving it, vertical velocity follows the ground. The
     * character keeps its velocity relative to the ground; Jolt gets the sum for the update only. One that [descends]
     * is [updated][update] after the bodies, or the platform it goes down with would still be in its way. Without
     * gravity nothing pulls it onto a floor below.
     */
    fun update(dt: Float, gravity: Vector3f, bodiesMoved: Boolean) {
        val carried = carry.active && carry.beforeStep(getPosition(scratch), dt, ahead = !bodiesMoved)
        character.getLinearVelocity(tempV)
        velocity.set(tempV.x, tempV.y, tempV.z)
        val leaving = velocity.y >= MOVING_AWAY_SPEED
        if (!leaving && standing && !guided) velocity.y = 0f
        val g = gravityScale
        if (standing && !guided) {
            slope.hold(getPosition(scratch), velocity, groundNormal(Vector3f()), Vector3f(gravity).mul(g), dt)
        }
        velocity.fma(g * dt, gravity)
        squeeze.start(getPosition(scratch), velocity, dt)
        if (carried) {
            carry.addTo(velocity)
            if (carry.firm) squeeze.carriedAt(velocity)
            if (carry.yaw != 0f) setRotation(getRotation(Quaternionf()).rotateLocalY(carry.yaw))
        }
        linearVelocity = velocity
        val jumpsOffDescent = carried && leaving && velocity.y <= 0f
        floor.prepare(getPosition(scratch), velocity, dt, standing, floats = jumpsOffDescent || g == 0f)
        val parts = floor.parts
        val pull = Vec3(gravity.x * g, gravity.y * g, gravity.z * g)
        repeat(parts) {
            floor.limitSlope(character)
            character.extendedUpdate(
                dt / parts, pull, floor.settings,
                broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter, allocator,
            )
            floor.judgeLanding(character)
        }
        if (carried) linearVelocity = carry.takeOff(linearVelocity, getPosition(scratch), gravityScale == 0f)
        others.hold(this)
    }

    /** Once the bodies have moved too: [bodyOf] finds the body it stands on, null for one that cannot carry. */
    fun afterStep(bodyOf: (Int) -> IRigidBodyHandle?) {
        val state = ground
        standing = state == EGroundState.OnGround
        val grounded = standing || state == EGroundState.OnSteepGround
        val id = if (grounded) character.groundBodyId else NO_BODY
        if (id != groundId) {
            groundId = id
            groundBody = if (grounded) bodyOf(id) else null
        }
        val lift = carry.afterStep(grounded, groundBody, linearVelocity)
        if (lift != 0f) linearVelocity = linearVelocity.add(0f, lift, 0f)
    }

    /** Frees the character (Jolt removes and destroys its inner body with it) and what it owns. */
    fun close() {
        character.close()
        capsules.standing.shape.close()
        capsules.crouching.shape.close()
        broadPhaseFilter.close()
        objectLayerFilter.close()
        bodyFilter.close()
        shapeFilter.close()
        floor.close()
    }

    companion object {
        /** Jolt's sample: 1.5 × the default penetration slop (0.02 m). */
        private const val MAX_PENETRATION = 0.03f
        private const val MOVING_AWAY_SPEED = 0.1f

        /** Jolt's invalid `BodyID`. */
        private const val NO_BODY = -1

        fun create(
            space: JoltCharacterSpace,
            desc: CharacterDescription,
            owner: GameObject,
            objectLayer: Int,
        ): JoltCharacter {
            val settings = CharacterVirtualSettings()
            try {
                val standing = JoltCapsule(desc, crouch = false, settings.characterPadding)
                val crouching = JoltCapsule(desc, crouch = true, settings.characterPadding)
                settings.setShape(standing.shape)
                settings.setInnerBodyShape(standing.shape)
                settings.setInnerBodyLayer(objectLayer)
                settings.setMaxSlopeAngle(desc.maxSlopeAngle)
                settings.setMass(desc.mass)
                settings.setMaxStrength(desc.maxStrength)
                val p = desc.position
                val q = desc.rotation
                val character = CharacterVirtual(
                    settings, RVec3(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()), Quat(q.x, q.y, q.z, q.w), 0L, space.system,
                )
                standing.supports(character)
                return JoltCharacter(space, owner, desc, character, JoltCapsules(standing, crouching), objectLayer)
            } finally {
                settings.close()
            }
        }
    }
}
