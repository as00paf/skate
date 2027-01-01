package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.animation.timeOf

/** The marks a skate clip may carry; the game follows them. */
object SkateMark {
    /** The deepest point before a pop. */
    const val CROUCH = "crouch"

    /** The tail starts to go down: the last moment to stand up without a pop. */
    const val SNAP = "snap"

    /** The board leaves the ground. */
    const val POP = "pop"
    const val FLICK = "flick"

    /** From here a landing counts. */
    const val CATCH = "catch"
    const val LAND = "land"

    /** A push moves the board from here to [TOE_OFF]. */
    const val PLANT = "plant"
    const val TOE_OFF = "toe_off"

    /** The pushing foot leaves the deck, before [PLANT]. */
    const val STEP_OFF = "step_off"

    /** The pushing foot is back on the deck. */
    const val STEP_ON = "step_on"
}

/** Clip seconds of a trick or a crouch from its [marks]. */
object TrickClip {

    /**
     * After a step of [dt] in the air: from the catch the clip stretches so that its landing meets the real one,
     * [landingIn] seconds away (NaN: not known yet, it plays on and waits there). Until then it plays as authored,
     * except that a short hop which still lands after the catch hurries from the flick on. Plays on for a clip without
     * these marks.
     */
    fun airborne(time: Float, marks: List<ClipMark>, landingIn: Float, dt: Float): Float {
        val caught = marks.timeOf(SkateMark.CATCH)
        val land = marks.timeOf(SkateMark.LAND)
        val next = time + dt
        if (caught == null || land == null) return next
        val flicked = time >= (marks.timeOf(SkateMark.FLICK) ?: caught)
        val hop = landingIn > 0f && time + landingIn > caught && time + landingIn < land
        return when {
            landingIn.isNaN() -> next.coerceAtMost(land)
            next > caught -> maxOf(time, caught).let { meetLanding(it, land, landingIn, next - it) }
            flicked && hop -> meetLanding(time, land, landingIn, dt)
            else -> next
        }
    }

    private fun meetLanding(from: Float, land: Float, landingIn: Float, step: Float): Float =
        from + (land - from).coerceAtLeast(0f) * (step / maxOf(landingIn, step)).coerceIn(0f, 1f)

    /**
     * The key of the clip for [asked], [popped] seconds into an ollie (null: no ollie). Just after the pop that is the
     * trick's own clip, which starts like an ollie; later it is the one that starts in the air.
     */
    fun askedInTheAir(asked: TrickType, popped: Float?, animations: Map<String, String>): String {
        val early = popped != null && popped < STILL_POPPING && asked.name in animations
        return if (early) asked.name else LATE + asked.name
    }

    private const val LATE = "LATE_"

    /** Seconds. */
    private const val STILL_POPPING = 0.08f

    /** Seconds from the pop to the catch; null for a clip that does not say. */
    fun caughtAfter(marks: List<ClipMark>): Float? =
        marks.timeOf(SkateMark.CATCH)?.minus(marks.timeOf(SkateMark.POP) ?: 0f)

    /**
     * After a step of [dt] with the pop held [held] (0..1) back: down toward the crouch mark, and when let go up again
     * to the snap mark, or straight back while he is still on his way down. [time] is NaN while he stands; so is the
     * result once he is up.
     */
    fun crouching(time: Float, marks: List<ClipMark>, held: Float, dt: Float): Float {
        val deepest = marks.timeOf(SkateMark.CROUCH) ?: return Float.NaN
        val up = marks.timeOf(SkateMark.SNAP) ?: marks.timeOf(SkateMark.POP) ?: deepest
        val now = if (time.isNaN()) 0f else time
        val goal = deepest * held.coerceAtMost(1f)
        val next = when {
            held > 0f -> if (now < goal) minOf(goal, now + dt) else maxOf(goal, now - dt)
            now < deepest -> now - dt
            else -> now + dt
        }
        return next.takeIf { held > 0f || (it > 0f && it < up) } ?: Float.NaN
    }
}
