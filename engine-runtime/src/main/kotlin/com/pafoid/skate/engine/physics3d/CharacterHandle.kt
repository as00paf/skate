package com.pafoid.skate.engine.physics3d

import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc

private val STILL: Vector3fc = Vector3f()

/** What a character stands on after the last step, as in Jolt's `CharacterBase::EGroundState`. */
enum class CharacterGround {
    /** On walkable ground (no steeper than its max slope angle). */
    ON_GROUND,

    /** Touching ground steeper than its max slope angle: it slides down. */
    ON_STEEP_GROUND,

    /** Touching something, but nothing below holds it up (a ledge edge, a wall). */
    NOT_SUPPORTED,

    /** Touching nothing. */
    IN_AIR,
    ;

    val standing: Boolean get() = this == ON_GROUND
}

/**
 * Jolt simulates a `CharacterVirtual`, the other backends a non-rotating dynamic capsule. Positions are the **feet**.
 */
interface ICharacterHandle {
    fun getPosition(out: Vector3f): Vector3f

    fun getRotation(out: Quaternionf): Quaternionf

    fun setRotation(rotation: Quaternionf)

    /** Moves the character to [position] (its feet) and [rotation]; [clearMotion] also stops it. */
    fun setPose(position: Vector3f, rotation: Quaternionf, clearMotion: Boolean)

    /**
     * Metres per second, relative to [groundVelocity]: zero when it stands still on a moving platform. Gravity is added
     * by the simulation; game code sets the walking velocity.
     */
    var linearVelocity: Vector3f

    /**
     * The velocity the ground carries the character with, in world space. In the air it is the horizontal speed kept
     * from the ground it left. A character placed by [setPose] has none until it stands on something that moves.
     */
    val groundVelocity: Vector3fc get() = STILL

    /** Multiplies the world's gravity on this character: 1 normal, 0 none (swimming). */
    var gravityScale: Float
        get() = 1f
        set(@Suppress("UNUSED_PARAMETER") value) {}

    /**
     * While true, the vertical velocity it is given leads it over steps: the character does not hold itself on the
     * ground.
     */
    var guided: Boolean
        get() = false
        set(@Suppress("UNUSED_PARAMETER") value) {}

    val mass: Float

    val groundState: CharacterGround

    /** Normal of the ground under the character after the last step (world up when there is none). */
    fun groundNormal(out: Vector3f): Vector3f

    val crouching: Boolean

    /**
     * Keeps the feet in place. Standing up is refused while something is in the way; true when the capsule now matches
     * [crouch].
     */
    fun setCrouching(crouch: Boolean): Boolean

    /** The rigid body that rays, shape casts and overlaps see for this character (Jolt's inner body, or the capsule). */
    val body: IRigidBodyHandle?
}
