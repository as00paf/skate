package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.animation.RootAxes
import com.pafoid.skate.engine.gameplay.ground.GrindEdge
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector2f
import org.joml.Vector3f

/** Contains no ECS or physics types, so steps are testable on their own. */
data class CharacterInput(
    /** x = right, y = forward, dead zone applied. */
    val move: Vector2f = Vector2f(),
    /** [move] was read from this machine's devices, through the walking actions. */
    val deviceMove: Boolean = false,
    /** Keys give full length on any key, so only [sprint] runs. */
    val digitalMove: Boolean = false,
    val sprint: Boolean = false,
    val jumpPressed: Boolean = false,
    val jumpHeld: Boolean = false,
    val mountPressed: Boolean = false,
    /** NaN when there is none. */
    val mountDistance: Float = Float.NaN,
    val crouch: Boolean = false,
    val crouched: Boolean = false,
    /** Free height above the feet, in metres; NaN when nothing is within the probe. */
    val overheadClearance: Float = Float.NaN,
    /** Width of the ground across the heading, in metres; NaN when wide. */
    val groundWidth: Float = Float.NaN,
    val grounded: Boolean = true,
    val horizontalSpeed: Float = 0f,
    /** + up. */
    val verticalSpeed: Float = 0f,
    /** x along +X, y along +Z. */
    val horizontalVelocity: Vector2f = Vector2f(),
    /** m/s², positive. */
    val gravity: Float = STANDARD_GRAVITY,
    /** The ground does not slow the body (a character's capsule has no friction): standing still takes braking. */
    val frictionless: Boolean = false,
    /** Of the ground a rider stands on; straight up on foot and in the air. */
    val groundNormal: Vector3f = Vector3f(WORLD_UP),
    /** Share of its speed the body loses per second by itself. */
    val linearDamping: Float = 0f,
    val groundTag: String? = null,
    /** What a rider can grind under his feet. */
    val grindEdge: GrindEdge? = null,
    /** Seconds until a rider in the air comes down; NaN when unknown or on the ground. */
    val landingIn: Float = Float.NaN,
    /** NaN when (almost) standing still. */
    val velocityYaw: Float = Float.NaN,
    /** Radians, 0 = +Z. */
    val yaw: Float = 0f,
    /** World space, at the feet. */
    val feet: Vector3f = Vector3f(),
    val cameraForward: Vector3f = Vector3f(0f, 0f, -1f),
    val cameraRight: Vector3f = Vector3f(1f, 0f, 0f),
    /** A first-person aim; NaN faces the move. */
    val faceYaw: Float = Float.NaN,
    /** Multiplies the walk and run speed (an aimed weapon). */
    val moveScale: Float = 1f,
    /** Which knee is in front, or on its way there, as he jumps. */
    val leftKneeLeads: Boolean = true,
    val actions: ActionQuery = ActionQuery.NONE,
)

data class CharacterMotion(
    val state: String,
    /** Null leaves physics untouched. */
    val horizontalVelocity: Vector3f? = null,
    /** NaN keeps the current one. */
    val targetYaw: Float = Float.NaN,
    /** 1/s; ignored when [snapYaw]. */
    val yawRate: Float = 0f,
    val snapYaw: Boolean = false,
    val impulse: Vector3f? = null,
    /** Played when [state] changed. */
    val animation: String? = null,
    val mount: MountRequest = MountRequest.NONE,
    /** NaN leaves it to gravity and the ground following. */
    val verticalVelocity: Float = Float.NaN,
    /** The body should crouch (crouching, sliding, crawling). */
    val crouch: Boolean = false,
    /** Playback rate of [animation]: 1 plays it at its authored speed. */
    val animationRate: Float = 1f,
    /** Playback rates of other states that may still play, by name: a push goes on when it is no longer asked. */
    val otherRates: Map<String, Float> = emptyMap(),
    /** Seconds into [animation], set every frame by a move that times its clip; NaN lets it play on. */
    val animationTime: Float = Float.NaN,
    /** The part of [animation]'s root movement the body makes itself. */
    val bodyMoves: RootAxes = RootAxes.NONE,
    /** Seconds to fade to [animation] when the character's own blend times have none for it; NaN: the default. */
    val blendTime: Float = Float.NaN,
    /** Left and right are alike in [animation]: it may be played mirrored, when his other foot is the nearer one. */
    val eitherFoot: Boolean = false,
)

const val STANDARD_GRAVITY = 9.81f
