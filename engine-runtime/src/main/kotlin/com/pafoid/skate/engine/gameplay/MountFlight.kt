package com.pafoid.skate.engine.gameplay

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
    /** From the hand to the ground and under the feet. */
    var throwSeconds: Float = 0.5f,
    /** Metres ahead of the feet where a thrown mount lands. */
    var throwAhead: Float = 0.6f,
)

/** A mount on its way to the hand that called it, or thrown from the hand to roll under the feet. */
class MountFlight {
    private enum class Kind { NONE, TO_HAND, THROWN }

    private var kind = Kind.NONE
    private var elapsed = 0f
    private var seconds = 0f
    private var ahead = 0f

    /** World space on the way to the hand; from the rider's feet in its heading frame once thrown. */
    private val startPosition = Vector3f()
    private val startRotation = Quaternionf()

    val active: Boolean get() = kind != Kind.NONE
    val thrown: Boolean get() = kind == Kind.THROWN

    /** The rider's feet are in the air until the thrown mount is nearly under them. */
    val feetOff: Boolean get() = thrown && progress < FEET_DOWN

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
        from: Vector3f, rotation: Quaternionf, feet: Vector3f, yaw: Float, duration: Float, landsAhead: Float,
    ) {
        start(Kind.THROWN, duration)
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
        val fall = (progress / LANDS_AT).coerceAtMost(1f)
        val roll = ((progress - LANDS_AT) / (1f - LANDS_AT)).coerceIn(0f, 1f)
        val left = ahead * (1f - roll * roll * (3f - 2f * roll))
        position.add(rotation.transform(Vector3f(0f, 0f, left)))
        if (fall >= 1f) return
        val start = Vector3f(startPosition).rotateY(yaw).add(feet)
        val side = Vector3f(position).sub(start).rotateY(-yaw)
        val forward = fall * (2f - fall)
        side.mul(fall * fall, fall * fall, forward).rotateY(yaw)
        position.set(start).add(side)
        Quaternionf().rotationY(yaw).mul(startRotation).slerp(rotation, sqrt(fall) * fall, rotation)
    }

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

        /** Shares of the throw. */
        const val LANDS_AT = 0.55f
        const val FEET_DOWN = 0.85f
    }
}
