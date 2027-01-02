package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.animation.timeOf
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import kotlinx.serialization.Serializable
import java.util.EnumMap
import kotlin.math.roundToInt

/** By the hand, and where on the board it holds. [clip] is the key in the skater's `animations`. */
enum class GrabType(val nameKey: String, val clip: String) {
    /** The front hand on the heel edge. */
    MELON("trick.melon", "GRAB_MELON"),

    /** The back hand on the toe edge. */
    INDY("trick.indy", "GRAB_INDY"),

    /** A hand on each edge. */
    DOUBLE("trick.double_grab", "GRAB_DOUBLE"),

    /** The front hand. */
    NOSEGRAB("trick.nosegrab", "GRAB_NOSE"),

    /** The back hand. */
    TAILGRAB("trick.tailgrab", "GRAB_TAIL"),

    /** Both hands on the nose. */
    ROCKET("trick.rocket_air", "GRAB_ROCKET");

    companion object {
        /**
         * For the hands that are asked for; null for none. [aim]: the trick stick, 1 toward the nose and -1 toward the
         * tail. In the middle each hand takes the edge between his feet on its own half of the board. An end out
         * of a hand's reach counts as the middle. [leftInFront]: his left hand is the one toward the nose.
         */
        fun of(left: Boolean, right: Boolean, aim: Float, leftInFront: Boolean, tuning: GrabTuning): GrabType? {
            val front = if (leftInFront) left else right
            val back = if (leftInFront) right else left
            val nose = aim >= tuning.aimThreshold
            val tail = aim <= -tuning.aimThreshold
            return when {
                front && back -> if (nose) ROCKET else DOUBLE
                front -> if (nose) NOSEGRAB else MELON
                back -> if (tail) TAILGRAB else INDY
                else -> null
            }
        }
    }
}

@Serializable
data class GrabTuning(
    /** For a grab that is let go at once. */
    @Range(min = 0.0) var points: Int = 100,
    /** On top of [points]. */
    @Range(min = 0.0) var pointsPerSecond: Int = 500,
    /** Seconds until the hand is on the board, as in the grab clips. Nothing counts before that, a bail neither. */
    @Range(min = 0.0) var reachSec: Float = 0.26f,
    /** How far (0 to 1) the trick stick is pushed to take the nose, or pulled to take the tail. */
    @Range(min = 0.0, max = 1.0) var aimThreshold: Float = 0.4f,
)

/** The hand on the board during one flight. Hands may change without letting go: that is one grab. */
class GrabHold {
    /** From the moment he reaches for the board; null when he does not. */
    var type: GrabType? = null
        private set

    /** Seconds since he began to reach. */
    var time = 0f
        private set

    /** What he let go of since the pop. */
    val done: List<ComboMove.Grab> get() = finished

    /** His hand is off the board again, and he has not done another trick since. */
    var over = false

    /** The half turn of the clips that play; it swaps which hand is in front. */
    var turned = false

    private val finished = ArrayList<ComboMove.Grab>()
    private val held = EnumMap<GrabType, Float>(GrabType::class.java)

    /** Landing now is a bail. */
    fun holds(s: SkateStateComponent): Boolean = held.isNotEmpty() && asked(s) != null

    /** Points so far of the grab he holds. */
    fun points(tuning: GrabTuning): Int =
        if (held.isEmpty()) 0 else tuning.points + (tuning.pointsPerSecond * held.values.sum()).roundToInt()

    /**
     * One step in the air. He waits for the catch of a trick, and does not begin when he lands
     * before his hand is there.
     */
    fun update(s: SkateStateComponent, landingIn: Float, dt: Float) {
        val asked = asked(s)
        when {
            asked == null -> letGo(s.grab)
            type != null -> {
                type = asked
                time += dt
                if (time >= s.grab.reachSec) held.merge(asked, dt, Float::plus)
            }
            caught(s) && !(landingIn < s.grab.reachSec) -> {
                type = asked
                over = false
            }
        }
    }

    fun letGo(tuning: GrabTuning) {
        over = over || type != null
        held.maxByOrNull { it.value }?.let { finished += ComboMove.Grab(it.key, points(tuning)) }
        type = null
        time = 0f
        held.clear()
    }

    /** Forgets everything. */
    fun reset() {
        type = null
        time = 0f
        over = false
        held.clear()
        finished.clear()
    }

    private fun asked(s: SkateStateComponent): GrabType? {
        val leftInFront = (s.preferredStance == PreferredStance.REGULAR) != turned
        return GrabType.of(s.intent.grabLeft, s.intent.grabRight, s.intent.grabAim, leftInFront, s.grab)
    }

    /** The request in the skater's `animations`, null when the trick or the flight goes on as it was. */
    val look: String? get() = type?.clip ?: LET_GO.takeIf { over }

    private fun caught(s: SkateStateComponent): Boolean {
        val catch = s.popMarks.timeOf(SkateMark.CATCH)?.takeIf { s.trick != null } ?: 0f
        return !s.trickUnfinished && s.popClipTime >= catch
    }

    private companion object {
        const val LET_GO = "GRAB_LET_GO"
    }
}
