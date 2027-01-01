package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.animation.ClipMark
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.sqrt

/** How a mount is held in a hand, called to it and thrown down from it. */
@Serializable
data class MountHandling(
    /**
     * Where the palm rests on the mount, in metres in the mount's frame (+X toward its lower edge in the hand, +Y up,
     * +Z the nose). The default is the middle of a skateboard's underside, the fingers round its edge.
     */
    @Contextual var grip: Vector3f = Vector3f(0.055f, 0.034f, 0f),
    /** From the ground to the hand. */
    var recallSeconds: Float = 0.25f,
    /** From the hand to the ground and under the feet, unless a throw-down clip has marks that say when. */
    var throwSeconds: Float = 0.5f,
    /** Metres ahead of the feet where a thrown mount lands. */
    var throwAhead: Float = 0.6f,
)

/** What a thrown mount does when, in shares of [seconds]. */
data class ThrowTiming(
    val seconds: Float,
    /** Leaves the hand: until then it moves with the palm. */
    val release: Float = 0f,
    val lands: Float = 0.55f,
    /** From here on the feet stand on it. */
    val feetDown: Float = 0.85f,
    /** Has come back under the rider. */
    val under: Float = 1f,
) {
    companion object {
        /** Of a clip with the marks `release`, `land`, `step_on` and `ride`, at its end; null without them. */
        fun of(marks: List<ClipMark>): ThrowTiming? {
            fun at(name: String) = marks.firstOrNull { it.name == name }?.time ?: Float.NaN
            val end = at("ride")
            val stepOn = at("step_on") / end
            return ThrowTiming(end, at("release") / end, at("land") / end, stepOn, stepOn)
                .takeIf { end > 0f && !(it.release + it.lands + stepOn).isNaN() }
        }
    }
}

private fun smooth(t: Float) = t * t * (3f - 2f * t)

/** A mount on its way to the hand that called it, or thrown from the hand to roll under the feet. */
class MountFlight {
    private enum class Kind { NONE, TO_HAND, THROWN }

    private var kind = Kind.NONE
    private var elapsed = 0f
    private var seconds = 0f
    private var ahead = 0f
    private var timing = ThrowTiming(0f)

    /** From where the clip has the mount to the palm: metres in the heading frame, and a turn in its own frame. */
    private val slip = Vector3f()
    private val slipTurn = Quaternionf()

    /** World space on the way to the hand; from the rider's feet in its heading frame once thrown. */
    private val startPosition = Vector3f()
    private val startRotation = Quaternionf()

    val active: Boolean get() = kind != Kind.NONE
    val thrown: Boolean get() = kind == Kind.THROWN

    /** Thrown, but still in the hand. */
    val held: Boolean get() = thrown && progress < timing.release

    /** The rider's feet are in the air until the thrown mount is nearly under them. */
    val feetOff: Boolean get() = thrown && progress < timing.feetDown

    /** How far a thrown mount is down to the ground, 0 to 1. */
    val fallen: Float get() = if (thrown) smooth((progress / timing.lands).coerceAtMost(1f)) else 1f

    /** m/s at which the rider and the thrown mount come together. */
    val closing: Float
        get() {
            if (!thrown) return 0f
            val share = back(progress)
            return ahead * 6f * share * (1f - share) / ((timing.under - timing.lands) * seconds)
        }

    val progress: Float get() = if (seconds > 0f) (elapsed / seconds).coerceIn(0f, 1f) else 1f

    /** A mount far away covers only the last [LONGEST_CALL] metres, or it would only flash past. */
    fun call(from: Vector3f, rotation: Quaternionf, feet: Vector3f, duration: Float) {
        start(Kind.TO_HAND, duration)
        val away = Vector3f(from.x - feet.x, 0f, from.z - feet.z)
        val distance = away.length()
        startPosition.set(from)
        if (distance > LONGEST_CALL) {
            startPosition.set(feet).add(away.mul(LONGEST_CALL / distance)).add(0f, CALL_HEIGHT, 0f)
        }
        startRotation.set(rotation)
    }

    @Suppress("LongParameterList") // the mount's pose, the rider's, and how to throw
    fun throwDown(
        from: Vector3f, rotation: Quaternionf, feet: Vector3f, yaw: Float, timing: ThrowTiming, landsAhead: Float,
    ) {
        start(Kind.THROWN, timing.seconds)
        this.timing = timing
        slip.zero()
        slipTurn.identity()
        startPosition.set(from).sub(feet).rotateY(-yaw)
        startRotation.rotationY(-yaw).mul(rotation)
        ahead = landsAhead
    }

    fun stop() {
        kind = Kind.NONE
    }

    fun advance(dt: Float) {
        if (!active) return
        elapsed += dt
        if (elapsed >= seconds) stop()
    }

    /** Turns the pose in the hand, in world space, into the one on the way there. */
    fun towardHand(position: Vector3f, rotation: Quaternionf) {
        if (kind != Kind.TO_HAND) return
        val t = progress * progress * (3f - 2f * progress)
        startPosition.lerp(position, t, position)
        startRotation.slerp(rotation, t, rotation)
    }

    /**
     * Turns the pose under the feet into the one on the way there: past the leg on its side, down flat ahead of the
     * feet, then back under them as the rider catches up with it.
     */
    fun underFeet(position: Vector3f, rotation: Quaternionf, feet: Vector3f, yaw: Float) {
        if (!thrown) return
        val fall = ((progress - timing.release) / (timing.lands - timing.release)).coerceIn(0f, 1f)
        val left = ahead * (1f - smooth(back(progress)))
        position.add(rotation.transform(Vector3f(0f, 0f, left)))
        if (fall >= 1f) return
        val start = Vector3f(startPosition).rotateY(yaw).add(feet)
        val side = Vector3f(position).sub(start).rotateY(-yaw)
        val forward = fall * (2f - fall)
        side.mul(fall * fall, fall * fall, forward).rotateY(yaw)
        position.set(start).add(side)
        Quaternionf().rotationY(yaw).mul(startRotation).slerp(rotation, sqrt(fall) * fall, rotation)
    }

    /** The mount is [held] at [hand] while the clip has it at [clip], both in world space. */
    fun slip(hand: MountPose, clip: MountPose, yaw: Float) {
        slip.set(hand.position).sub(clip.position).rotateY(-yaw)
        slipTurn.set(clip.rotation).conjugate().mul(hand.rotation)
    }

    /** Takes the clip's pose of the mount, in world space, to where it left the hand, and less so until it lands. */
    fun settle(pose: MountPose, yaw: Float) {
        if (!thrown || progress >= timing.lands) return
        val left = 1f - smooth((progress - timing.release) / (timing.lands - timing.release))
        pose.position.add(Vector3f(slip).mul(left).rotateY(yaw))
        pose.rotation.mul(Quaternionf().slerp(slipTurn, left))
    }

    /** How much of the way back under the feet it has rolled. */
    private fun back(progress: Float) = ((progress - timing.lands) / (timing.under - timing.lands)).coerceIn(0f, 1f)

    private fun start(next: Kind, duration: Float) {
        kind = if (duration > 0f) next else Kind.NONE
        seconds = duration
        elapsed = 0f
    }

    private companion object {
        /** Metres. */
        const val LONGEST_CALL = 2.5f

        /** Metres above the feet: a board's centre when it stands on the ground. */
        const val CALL_HEIGHT = 0.05f
    }
}
