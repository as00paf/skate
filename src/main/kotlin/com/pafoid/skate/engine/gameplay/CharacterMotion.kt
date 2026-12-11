package com.pafoid.skate.engine.gameplay

import org.joml.Vector2f
import org.joml.Vector3f

/** Per-frame snapshot a character state step (`LocomotionStep`, a game's own) decides from. Contains no ECS or physics types. */
data class CharacterInput(
    /** Stick/keys, x = right, y = forward, dead zone already applied by the input system. */
    val move: Vector2f = Vector2f(),
    /** [move] comes from keys: full length on any key, so only [sprint] runs (GPL-47). */
    val digitalMove: Boolean = false,
    val sprint: Boolean = false,
    val jumpPressed: Boolean = false,
    val jumpHeld: Boolean = false,
    /** Edge: the mount toggle action was pressed this frame. */
    val mountPressed: Boolean = false,
    /** Distance in meters to the character's mount target, NaN when there is none. */
    val mountDistance: Float = Float.NaN,
    val crouch: Boolean = false,
    /** The body is in its crouching capsule (a `CharacterBody3D`'s `isCrouched`, GPL-60): it walks slower. */
    val crouched: Boolean = false,
    val grounded: Boolean = true,
    /** Horizontal speed of the body in m/s. */
    val horizontalSpeed: Float = 0f,
    /** Vertical speed of the body in m/s, + up. */
    val verticalSpeed: Float = 0f,
    /** Horizontal velocity of the body in m/s: x along +X, y along +Z. */
    val horizontalVelocity: Vector2f = Vector2f(),
    /** Strength of the gravity on the body (m/s², positive). */
    val gravity: Float = STANDARD_GRAVITY,
    /** [GameObject.tag] of the surface under the feet (rails, ledges...), null when none or untagged. */
    val groundTag: String? = null,
    /** Heading of the horizontal velocity in radians, NaN when (almost) standing still. */
    val velocityYaw: Float = Float.NaN,
    /** Current heading around Y in radians (0 = +Z). */
    val yaw: Float = 0f,
    val cameraForward: Vector3f = Vector3f(0f, 0f, -1f),
    val cameraRight: Vector3f = Vector3f(1f, 0f, 0f),
    /** Heading the body faces whatever the move (a first-person aim, GPL-73), radians; NaN: it faces the move. */
    val faceYaw: Float = Float.NaN,
    /** This frame's actions for steps with their own (a ride or vehicle), and their input contexts (INP-10). */
    val actions: ActionQuery = ActionQuery.NONE,
)

/** What a state step asks `CharacterMotionSystem` to apply this frame (through `MotionIntent`). */
data class CharacterMotion(
    val state: String,
    /** World horizontal velocity (x/z) to set, or null to leave physics untouched. */
    val horizontalVelocity: Vector3f? = null,
    /** Desired heading in radians; NaN keeps the current one. */
    val targetYaw: Float = Float.NaN,
    /** Smoothing rate in 1/s for reaching [targetYaw]; ignored when [snapYaw]. */
    val yawRate: Float = 0f,
    val snapYaw: Boolean = false,
    val impulse: Vector3f? = null,
    /** Animation clip to play when [state] changed. */
    val animation: String? = null,
    /** Mount change that happened this frame; the system places the mount accordingly. */
    val mount: MountRequest = MountRequest.NONE,
    /** World vertical velocity to set (swimming, GPL-29); NaN leaves it to gravity and the ground following. */
    val verticalVelocity: Float = Float.NaN,
)

/** Earth gravity (m/s²): the default world gravity's strength. */
const val STANDARD_GRAVITY = 9.81f
