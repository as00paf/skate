package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.BodyFilter
import com.github.stephengold.joltjni.CharacterVirtual
import com.github.stephengold.joltjni.CharacterVirtualSettings
import com.github.stephengold.joltjni.ExtendedUpdateSettings
import com.github.stephengold.joltjni.PhysicsSystem
import com.github.stephengold.joltjni.Quat
import com.github.stephengold.joltjni.RVec3
import com.github.stephengold.joltjni.ShapeFilter
import com.github.stephengold.joltjni.ShapeRefC
import com.github.stephengold.joltjni.TempAllocator
import com.github.stephengold.joltjni.Vec3
import com.github.stephengold.joltjni.enumerate.EGroundState
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.CharacterDescription
import com.pafoid.skate.engine.physics3d.CharacterGround
import com.pafoid.skate.engine.physics3d.ICharacterHandle
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.ShapePart
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.max

/**
 * A `CharacterBody3D` on Jolt (PHY-19e): a `CharacterVirtual` standing on its feet (its capsules are raised by their
 * centre height), with an inner kinematic body that rays, shape casts and contacts see ([inner], registered by
 * [JoltPhysics3D]). [update] runs before each physics step: the velocity game code set, gravity, then Jolt's
 * `ExtendedUpdate` (stick to the floor going down, walk up steps to `stepHeight`), filtered by the character's layers.
 */
internal class JoltCharacter private constructor(
    private val system: PhysicsSystem,
    private val allocator: TempAllocator,
    val owner: GameObject,
    val desc: CharacterDescription,
    val character: CharacterVirtual,
    private val standingShape: ShapeRefC,
    private val crouchingShape: ShapeRefC,
    objectLayer: Int,
) : ICharacterHandle {
    private val broadPhaseFilter = system.getDefaultBroadPhaseLayerFilter(objectLayer)
    private val objectLayerFilter = system.getDefaultLayerFilter(objectLayer)
    private val bodyFilter = BodyFilter()
    private val shapeFilter = ShapeFilter()
    private val updateSettings = ExtendedUpdateSettings()
        .setStickToFloorStepDown(Vec3(0f, -max(desc.stepHeight, MIN_STICK_DOWN), 0f))
        .setWalkStairsStepUp(Vec3(0f, desc.stepHeight, 0f))
    private val tempR = RVec3()
    private val tempV = Vec3()

    /** The inner body's handle, set by [JoltPhysics3D] once registered. */
    var inner: JoltRigidBodyHandle? = null

    /** Trigger bodies the character overlapped after the last step (for enter / exit events). */
    val triggers = LinkedHashSet<Int>()

    /** Native objects this character owns (freed by [close]). */
    val ownedNativeObjects
        get() = listOf(character, standingShape, crouchingShape, broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter, updateSettings)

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
    }

    override var gravityScale: Float = 1f

    override var linearVelocity: Vector3f
        get() {
            character.getLinearVelocity(tempV)
            return Vector3f(tempV.x, tempV.y, tempV.z)
        }
        set(value) = character.setLinearVelocity(value.x, value.y, value.z)

    override val groundState: CharacterGround
        get() = when (character.groundState) {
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
        val shape = if (crouch) crouchingShape else standingShape
        // Jolt refuses the larger capsule while it would overlap something (standing up under a ceiling)
        if (!character.setShape(shape, MAX_PENETRATION, broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter, allocator)) {
            return false
        }
        character.setInnerBodyShape(shape)
        inner?.parts = listOf(ShapePart(desc.capsule(crouch), Vector3f(0f, desc.centerHeight(crouch), 0f)))
        crouching = crouch
        return true
    }

    /** The capsule in use, standing on its origin (the feet). */
    val currentShape: ShapeRefC get() = if (crouching) crouchingShape else standingShape

    /**
     * One step of walking (Jolt's `CharacterVirtualTest`): on the ground and not moving away from it, the vertical
     * velocity follows the ground; then gravity, then `ExtendedUpdate`.
     */
    fun update(dt: Float, gravity: Vector3f) {
        character.getLinearVelocity(tempV)
        var vx = tempV.x
        var vy = tempV.y
        var vz = tempV.z
        if (character.groundState == EGroundState.OnGround) {
            character.getGroundVelocity(tempV)
            if (vy - tempV.y < MOVING_AWAY_SPEED) vy = tempV.y
        }
        // Per-character gravity (PHY-60): the walk's gravity and the stick-to-floor / step-down direction both scale
        val g = gravityScale
        vx += gravity.x * g * dt
        vy += gravity.y * g * dt
        vz += gravity.z * g * dt
        character.setLinearVelocity(vx, vy, vz)
        character.extendedUpdate(
            dt, Vec3(gravity.x * g, gravity.y * g, gravity.z * g), updateSettings,
            broadPhaseFilter, objectLayerFilter, bodyFilter, shapeFilter, allocator,
        )
    }

    /** Frees the character (Jolt removes and destroys its inner body with it) and what it owns. */
    fun close() {
        character.close()
        standingShape.close()
        crouchingShape.close()
        broadPhaseFilter.close()
        objectLayerFilter.close()
        bodyFilter.close()
        shapeFilter.close()
        updateSettings.close()
    }

    companion object {
        /** Jolt's sample: 1.5 × the default penetration slop (0.02 m). */
        private const val MAX_PENETRATION = 0.03f
        private const val MOVING_AWAY_SPEED = 0.1f
        private const val MIN_STICK_DOWN = 0.1f

        fun create(
            system: PhysicsSystem,
            allocator: TempAllocator,
            desc: CharacterDescription,
            owner: GameObject,
            objectLayer: Int,
        ): JoltCharacter {
            val standing = JoltShapes.raised(desc.capsule(false), desc.centerHeight(false))
            val crouching = JoltShapes.raised(desc.capsule(true), desc.centerHeight(true))
            val settings = CharacterVirtualSettings()
            try {
                settings.setShape(standing)
                settings.setInnerBodyShape(standing)
                settings.setInnerBodyLayer(objectLayer)
                settings.setMaxSlopeAngle(desc.maxSlopeAngle)
                settings.setMass(desc.mass)
                settings.setMaxStrength(desc.maxStrength)
                val p = desc.position
                val q = desc.rotation
                val character = CharacterVirtual(
                    settings, RVec3(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()), Quat(q.x, q.y, q.z, q.w), 0L, system,
                )
                return JoltCharacter(system, allocator, owner, desc, character, standing, crouching, objectLayer)
            } finally {
                settings.close()
            }
        }
    }
}
