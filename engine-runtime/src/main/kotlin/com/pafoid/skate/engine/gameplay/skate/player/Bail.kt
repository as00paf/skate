package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollLaunch
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountLaunch
import com.pafoid.skate.engine.gameplay.MountMath
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs

enum class BailCause {
    LANDED_HARD,
    LANDED_SIDEWAYS,

    /** The board was not under his feet yet. */
    TRICK_MISSED,

    /** To the board, in a grab. */
    HELD_ON,
    FELL_BACK,
    FELL_FORWARD,

    /** Too slow in a grind. */
    STALLED,

    /** Asked for from outside. */
    KNOCKED_OFF,
}

/**
 * What follows when a ride goes wrong, off the board: he runs it out, or he falls as a ragdoll and gets up. The times
 * and distances are those of the clips.
 */
class Bail {
    var cause = BailCause.KNOCKED_OFF

    /** m/s he came down with. */
    var impact = 0f

    private var time = Float.NaN
    private var still = 0f
    private var getsUp: String? = null
    private var yaw = 0f
    private var turn = 0f
    private val way = Vector3f()

    val active: Boolean get() = !time.isNaN()

    /** As a ragdoll; false again once he gets up. */
    var falling = false
        private set

    /** m/s as he left the board. */
    var speed = 0f
        private set

    /** The way he goes, seen from the board: 0 over an end, 1 over his toes, -1 over his heels. */
    var side = 0f
        private set

    /** How much of the board's height he still has. */
    val raised: Float
        get() = if (!active || falling || getsUp != null) 1f else 1f - ease(time / DOWN)

    val onHisWayDown: Boolean get() = active && !falling && getsUp == null

    /** Returns what the board does. [backward]: he goes the way his back is to. */
    fun start(
        input: CharacterInput, tuning: BailTuning, goofy: Boolean, backward: Boolean, ragdoll: RagdollComponent?,
    ): MountLaunch {
        time = 0f
        still = 0f
        getsUp = null
        speed = input.horizontalSpeed
        yaw = if (backward) input.yaw + PI.toFloat() else input.yaw
        val travel = input.velocityYaw.takeIf { it.isFinite() && speed > STANDS } ?: yaw
        way.set(MotionMath.directionOfYaw(travel))
        turn = MotionMath.wrapAngle(travel - yaw)
        side = (turn / QUARTER * if (goofy != backward) 1f else -1f).coerceIn(-1f, 1f)
        falling = ragdoll != null && cause.falls(speed, impact, tuning)
        if (falling) ragdoll?.let { fall(it, input) }
        return BailLaunch(cause, way, speed, side, tuning.boardRollsAtMost).board(input.yaw, goofy)
    }

    /** His feet stop and the rest of him goes on. */
    private fun fall(ragdoll: RagdollComponent, input: CharacterInput) {
        val tips = Vector3f(0f, 1f, 0f).cross(way)
        if (cause == BailCause.FELL_BACK) tips.negate()
        val drop = input.verticalSpeed.coerceIn(-MOST_DROP, 0f)
        val velocity = Vector3f(way).mul(speed * FEET_KEEP).setComponent(1, drop + HOP)
        ragdoll.launch = RagdollLaunch(velocity, tips.mul(TIPS + speed * TIPS_PER_SPEED), Vector3f(input.feet))
        ragdoll.ignoredLayers = MountMath.MOUNT_LAYER
        ragdoll.state = RagdollState.POWERED
    }

    /** False once he walks. */
    fun advance(input: CharacterInput, ragdoll: RagdollComponent?, dt: Float): Boolean {
        time += dt
        when {
            falling -> ragdoll?.let { lie(it, dt) } ?: stop()
            getsUp != null -> if (time >= GETS_UP) stop()
            runsFree(input) -> stop()
        }
        return active
    }

    private fun lie(ragdoll: RagdollComponent, dt: Float) {
        if (time > BRACES) ragdoll.state = RagdollState.RAGDOLL
        val moves = ragdoll.bone("Hips")?.linearVelocity ?: Vector3f()
        still = if (moves.length() < STANDS_UP_BELOW) still + dt else 0f
        val rolls = time > LIES_AT_MOST && abs(moves.y) < 1f
        if (rolls || time > LIES && still > STAYS) getUp(ragdoll)
    }

    /** At the end, or sooner when the player takes over or the ground is gone. */
    private fun runsFree(input: CharacterInput): Boolean {
        val jumps = input.jumpPressed && time > CATCHES_HIMSELF
        val walks = speed < SLOW && input.move.length() > HALF && time > STEPPED_OFF
        return time >= RUNS || jumps || walks || !input.grounded && time > DOWN
    }

    /** Turned so that the clip starts as he lies: head ahead on his belly, feet ahead on his back. */
    private fun getUp(ragdoll: RagdollComponent) {
        falling = false
        time = 0f
        ragdoll.state = RagdollState.BLENDING
        val lies = ragdoll.liesAlong() ?: return Unit.also { getsUp = FROM_BELLY }
        getsUp = if (lies.onHisBack) FROM_BACK else FROM_BELLY
        yaw = lies.yaw
    }

    /** Where he lies while he falls, in world space. */
    fun lies(ragdoll: RagdollComponent?): Vector3f? = ragdoll?.takeIf { falling }?.let { it.placeOf("Hips") }

    /** [clips]: the skater's `animations`. */
    fun motion(
        input: CharacterInput, ragdoll: RagdollComponent?, clips: Map<String, String>, dt: Float,
    ): CharacterMotion {
        val up = getsUp
        fun motion(velocity: Vector3f, clip: String, targetYaw: Float = Float.NaN, at: Float = Float.NaN) =
            CharacterMotion(
                NAME, horizontalVelocity = velocity, targetYaw = targetYaw, snapYaw = true,
                animation = clips[clip], animationTime = at,
            )
        return when {
            falling -> {
                val after = lies(ragdoll)?.sub(input.feet)?.setComponent(1, 0f)?.mul(FOLLOWS / dt)
                    ?: Vector3f(way).mul(speed)
                if (after.length() > FASTEST) after.normalize(FASTEST)
                motion(after, FALL)
            }
            up != null -> motion(Vector3f(), up, yaw, time)
            else -> {
                val kept = 1f - LOSES * ease((time - SLOWS) / (RUNS - SLOWS))
                motion(Vector3f(way).mul(speed * kept), RUN, yaw + turn * ease(time / TURNS), time)
            }
        }
    }

    fun stop() {
        time = Float.NaN
        falling = false
        getsUp = null
    }

    fun reset() {
        stop()
        side = 0f
        speed = 0f
        cause = BailCause.KNOCKED_OFF
        impact = 0f
    }

    companion object {
        /** The state of the character, and the keys in the skater's `animations`. */
        const val NAME = "BAIL"
        const val RUN = "BAIL_RUN"
        const val FALL = "BAIL_FALL"
        const val FROM_BELLY = "GET_UP_FRONT"
        const val FROM_BACK = "GET_UP_BACK"

        internal const val QUARTER = (PI / 2).toFloat()
        private const val HALF = 0.5f

        /** Seconds. */
        private const val RUNS = 1.05f
        private const val TURNS = 0.4f
        private const val DOWN = 0.3f
        private const val SLOWS = 0.15f
        private const val CATCHES_HIMSELF = 0.35f
        private const val STEPPED_OFF = 0.6f
        private const val GETS_UP = 1.5f
        private const val BRACES = 0.4f
        private const val LIES = 0.9f
        private const val LIES_AT_MOST = 3.5f
        private const val STAYS = 0.15f

        /** Share of his speed that running it out takes. */
        private const val LOSES = 0.5f

        /** m/s. */
        private const val STANDS = 0.3f
        private const val SLOW = 2f
        private const val STANDS_UP_BELOW = 1f
        private const val FASTEST = 15f
        private const val MOST_DROP = 5f
        private const val HOP = 0.8f

        private const val FEET_KEEP = 0.55f

        /** rad/s, and for each m/s. */
        private const val TIPS = 0.8f
        private const val TIPS_PER_SPEED = 0.45f

        /** Share of the gap to the ragdoll that the body makes up in a frame. */
        private const val FOLLOWS = 0.5f
    }
}
