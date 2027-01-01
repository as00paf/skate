package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.animation.timeOf
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.MotionMath

/** A clip that pushes, [time] seconds in: the foot moves the board from [plant] to [toeOff]. */
data class PushClip(val state: String, val time: Float, val duration: Float, val plant: Float, val toeOff: Float) {

    /** How much of one push lies between the clip seconds [from] and [to], 0..1. A [to] before [from] went round. */
    fun share(from: Float, to: Float): Float =
        if (to < from) {
            share(from, duration) + share(0f, to)
        } else {
            (minOf(to, toeOff) - maxOf(from, plant)).coerceAtLeast(0f) / (toeOff - plant)
        }

    companion object {
        /** Null when the marks do not say when the foot pushes. */
        fun of(state: String, time: Float, duration: Float, marks: List<ClipMark>): PushClip? {
            val plant = marks.timeOf(SkateMark.PLANT)
            val toeOff = marks.timeOf(SkateMark.TOE_OFF)
            return if (plant == null || toeOff == null || toeOff <= plant) {
                null
            } else {
                PushClip(state, time, duration, plant, toeOff)
            }
        }

        /** The timing of [tuning], for a skater whose clip has no marks or who has none. */
        fun of(tuning: PushTuning, time: Float): PushClip {
            val plant = tuning.plant.coerceAtLeast(0f)
            val toeOff = maxOf(tuning.toeOff, plant + SHORTEST)
            return PushClip("", time, maxOf(tuning.cycleSeconds, toeOff), plant, toeOff)
        }

        private const val SHORTEST = 0.01f
    }
}

/** The push that is going on. A push once begun goes on to its toe-off, also when the button is let go. */
class PushStroke {
    /** The foot has not left the ground yet. */
    var unfinished: Boolean = false
        private set

    /** With the front foot; kept until the next push begins. */
    var mongo: Boolean = false
        private set

    /** How much of a push the last [advance] did, 0..1. */
    var share: Float = 0f
        private set

    private var clip: String? = null
    private var time = 0f

    fun begin(mongo: Boolean) {
        reset()
        unfinished = true
        this.mongo = mongo
    }

    /** The clip that pushes stopped playing: what was not pushed yet is lost. */
    fun drop() {
        unfinished = false
        clip = null
        share = 0f
    }

    fun reset() {
        drop()
        mongo = false
        time = 0f
    }

    /** Null [playing]: another clip plays, he does not push now. [asked]: the foot of a held button, or null. */
    fun advance(playing: PushClip?, held: Boolean, asked: Boolean?) {
        share = 0f
        if (playing == null) {
            clip = null
            return
        }
        val goesOn = clip == playing.state
        val from = if (goesOn) time else playing.time
        val again = playing.time < from
        val starts = again || !goesOn
        if (held && !unfinished && starts) {
            unfinished = true
            mongo = asked ?: false
        }
        clip = playing.state
        time = playing.time
        if (!unfinished) return
        share = playing.share(from, playing.time)
        if (playing.time >= playing.toeOff && (again || from < playing.toeOff)) unfinished = false
    }

    /** Without a clip to follow: on the clock of [tuning], from the start of the push. */
    fun advance(tuning: PushTuning, held: Boolean, asked: Boolean?, dt: Float) {
        val before = PushClip.of(tuning, if (clip == null) 0f else time)
        if (clip == null) advance(before, held, asked)
        advance(before.copy(time = (before.time + dt) % before.duration), held, asked)
    }
}

/**
 * As far as the clip that plays now, at whatever rate and in whichever state of the controller. To [crouch] ends it.
 */
internal fun PushStroke.follow(animator: Animator?, s: SkateStateComponent, crouch: Float, dt: Float) {
    if (crouch > 0f) drop()
    val playing = animator?.stateMachine?.let {
        val motion = it.motionOf(it.leadState)
        val seconds = motion.duration(it.parameters)
        PushClip.of(it.leadState, it.leadTime * seconds, seconds, motion.marks)
    }
    val marked = playing != null ||
        s.animations[SkateState.PUSH.name]?.let { PushClip.of(it, 0f, 0f, animator?.marksOf(it).orEmpty()) } != null
    if (marked) advance(playing, s.pushHeld, s.mongoAsked) else advance(s.push, s.pushHeld, s.mongoAsked, dt)
}

/**
 * [speed] after [share] of a push. A whole push gives [PushTuning.gain] from standing and less the faster he goes, down
 * to nothing at [PushTuning.noGainSpeed], in however many steps. `StrictMath`: the same on every machine.
 */
fun PushTuning.pushed(speed: Float, share: Float, mongo: Boolean): Float {
    if (share <= 0f || speed >= noGainSpeed) return speed
    val whole = gain * (if (mongo) mongoGain else 1f)
    val left = (1f - whole / noGainSpeed).coerceIn(0f, 1f)
    return noGainSpeed - (noGainSpeed - speed) * StrictMath.pow(left.toDouble(), share.toDouble()).toFloat()
}

/** [speed] after rolling for [dt] seconds on wheels and through the air. */
fun RideTuning.rolled(speed: Float, dt: Float): Float =
    MotionMath.approach(speed, 0f, (rollingResistance + airDrag * speed * speed) * dt)
