package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.CharacterGround
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.ICharacterHandle
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.LayerMask
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.utils.WORLD_UP
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Used instead of a [RigidBody3D]. The object's Transform is the character's feet (the bottom of the capsule); the
 * simulation adds gravity to [linearVelocity]. A body that moves or turns under it (a platform, a lift) takes it along,
 * and a jump keeps that speed.
 */
@Serializable
data class CharacterBody3D(
    /** Capsule radius, in metres. */
    @field:Range(min = 0.05, max = 5.0, step = 0.01)
    var radius: Float = 0.3f,
    /** Standing height of the capsule's straight part (total height adds 2 × [radius]), in metres. */
    @field:Range(min = 0.0, max = 10.0, step = 0.01)
    var height: Float = 1.2f,
    /** Crouching height of the capsule's straight part, in metres. */
    @field:Range(min = 0.0, max = 10.0, step = 0.01)
    var crouchHeight: Float = 0.6f,
    /** Kilograms; how hard the character pushes back on what it bumps into. */
    @field:Range(min = 1.0, max = 10000.0, step = 1.0)
    var mass: Float = 70f,
    /** Steepest walkable slope, in degrees; steeper ground makes it slide. */
    @field:Range(min = 0.0, max = 89.0, step = 1.0)
    var maxSlopeAngle: Float = 50f,
    /** Highest step it walks up without jumping, in metres. */
    @field:Range(min = 0.0, max = 2.0, step = 0.01)
    var stepHeight: Float = 0.35f,
    /** Largest force it pushes dynamic bodies with, in newtons. */
    @field:Range(min = 0.0, max = 100000.0, step = 10.0)
    var maxStrength: Float = 100f,
    @field:LayerMask(single = true)
    var collisionLayer: Int = 1,
    /** Layer bit flags it collides with; the project's layer matrix narrows it ([effectiveCollisionMask]). */
    @field:LayerMask
    var collisionMask: Int = ALL_LAYERS,
) : Component(), IPhysicsBody3D {

    /** 1 normal, 0 none (the swim system sets it while swimming). Takes effect at once, in Play too. */
    @field:Range(min = -2.0, max = 4.0, step = 0.05)
    var gravityScale: Float = 1f
        set(value) {
            field = value
            rawCharacter?.gravityScale = value
        }

    /** The backend character; null until `PhysicsSystem` adds it. A new one gets this component's [gravityScale]. */
    @Transient
    var rawCharacter: ICharacterHandle? = null
        set(value) {
            field = value
            if (value != null && value.gravityScale != gravityScale) value.gravityScale = gravityScale
        }

    /** Set to crouch; cleared to stand up again (which waits while something is overhead). */
    @Transient
    var crouching: Boolean = false

    /**
     * While set, steps leave it where it was last placed: something else moves it (a move, a cutscene), and
     * [linearVelocity] only says how fast. Physics moves it on from there once cleared.
     */
    @Transient
    var held: Boolean = false

    @Transient
    var isCrouched: Boolean = false
        internal set

    @Transient
    var groundState: CharacterGround = CharacterGround.IN_AIR
        internal set

    @Transient
    val groundNormal: Vector3f = Vector3f(WORLD_UP)

    /**
     * What the ground carries it with, in world space (m/s): the motion of a platform under its feet, and in the air
     * the horizontal speed kept from the platform it left. [linearVelocity] is relative to it.
     */
    @Transient
    val groundVelocity: Vector3f = Vector3f()

    /** Forces applied since the last fixed step; `PhysicsSystem` turns them into velocity and clears them. */
    @Transient
    internal val pendingForce = Vector3f()

    fun effectiveCollisionMask(table: CollisionLayerTable = Physics3DFactory.collisionLayers): Int =
        table.effectiveMask(collisionLayer, collisionMask)

    val standingHeight: Float get() = height + 2f * radius

    /** Relative to [groundVelocity]: zero when it stands still on a moving platform. */
    override var linearVelocity: Vector3f
        get() = rawCharacter?.linearVelocity ?: Vector3f()
        set(value) {
            rawCharacter?.linearVelocity = value
        }

    /** A character does not spin: always zero, and setting it does nothing. */
    override var angularVelocity: Vector3f
        get() = Vector3f()
        set(@Suppress("UNUSED_PARAMETER") value) {}

    override fun applyCentralForce(force: Vector3f) {
        pendingForce.add(force)
    }

    override fun applyImpulse(impulse: Vector3f) {
        val handle = rawCharacter ?: return
        handle.linearVelocity = handle.linearVelocity.fma(1f / handle.mass, impulse)
    }

    override fun applyTorqueImpulse(torque: Vector3f) {}

    /** Applied at the centre: a character does not spin. */
    override fun applyForce(force: Vector3f, relPos: Vector3f) = applyCentralForce(force)

    /** In world space, the motion of the ground included. */
    override fun getVelocityInPoint(worldPos: Vector3f): Vector3f = linearVelocity.add(groundVelocity)

    override fun getRotation(): Quaternionf =
        rawCharacter?.getRotation(Quaternionf()) ?: transformRotation()

    override fun setRotation(rotation: Quaternionf) {
        rawCharacter?.setRotation(rotation)
    }

    /** The feet position. */
    override fun getWorldPosition(): Vector3f =
        rawCharacter?.getPosition(Vector3f()) ?: Vector3f(gameObject?.getComponent<Transform>()?.translation ?: Vector3f())

    private fun transformRotation(): Quaternionf {
        val t = gameObject?.getComponent<Transform>() ?: return Quaternionf()
        return Quaternionf(t.orientation)
    }
}
