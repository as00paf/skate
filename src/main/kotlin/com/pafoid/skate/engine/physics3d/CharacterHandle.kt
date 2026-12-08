package com.pafoid.skate.engine.physics3d

import org.joml.Quaternionf
import org.joml.Vector3f

/** What a character stands on after the last step (PHY-19e), as in Jolt's `CharacterBase::EGroundState`. */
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

    /** True on walkable ground. */
    val standing: Boolean get() = this == ON_GROUND
}

/**
 * The backend side of a `CharacterBody3D` (PHY-19e): a capsule that walks. Jolt simulates a `CharacterVirtual`
 * (`JoltCharacter`); the other backends a dynamic capsule that does not rotate ([RigidBodyCharacter]).
 *
 * Positions are the character's **feet**: the bottom of the capsule.
 */
interface ICharacterHandle {
    fun getPosition(out: Vector3f): Vector3f

    fun getRotation(out: Quaternionf): Quaternionf

    fun setRotation(rotation: Quaternionf)

    /** Moves the character to [position] (its feet) and [rotation]; [clearMotion] also stops it. */
    fun setPose(position: Vector3f, rotation: Quaternionf, clearMotion: Boolean)

    /** Metres per second. Gravity is added by the simulation; game code sets the walking velocity. */
    var linearVelocity: Vector3f

    /** Multiplies the world's gravity on this character (PHY-60): 1 normal, 0 none (swimming, GPL-29 §4.4). */
    var gravityScale: Float
        get() = 1f
        set(@Suppress("UNUSED_PARAMETER") value) {}

    val mass: Float

    /** Ground state after the last step. */
    val groundState: CharacterGround

    /** Normal of the ground under the character after the last step (world up when there is none). */
    fun groundNormal(out: Vector3f): Vector3f

    /** True while the crouching capsule is in use. */
    val crouching: Boolean

    /**
     * Switches to the crouching ([crouch] true) or standing capsule, keeping the feet in place. Standing up is refused
     * while something is in the way; returns true when the capsule now matches [crouch].
     */
    fun setCrouching(crouch: Boolean): Boolean

    /** The rigid body that rays, shape casts and overlaps see for this character (Jolt's inner body, or the capsule). */
    val body: IRigidBodyHandle?
}
