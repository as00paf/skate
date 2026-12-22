package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.Scene

/**
 * Plays a [ReplayBuffer] back. Assigning it to [Scene.replay] switches the scene to replay mode: `SystemManager` runs
 * only the systems that run in replay, each track saves the live state it will change ([ReplayTrack.enterReplay]),
 * and setting [Scene.replay] back to null restores it, so the game resumes exactly where it was.
 *
 * Playback time is free: [playing], [speed], [reverse], [seek] (scrub) and the [inMark] / [outMark] range. Each
 * frame [advance] moves the time and [apply] puts the scene in the interpolated recorded state. The buffer must not
 * record while it plays (the recorder does not run in replay mode).
 */
class ReplayPlayback(val buffer: ReplayBuffer) {
    /** Oldest recorded time, in the recorder's seconds. */
    val startTime: Double = buffer.startTime

    /** Newest recorded time. */
    val endTime: Double = buffer.endTime

    var inMark: Double = startTime
        set(value) {
            field = value.coerceIn(startTime, outMark)
            time = time.coerceIn(field, outMark)
        }

    var outMark: Double = endTime
        set(value) {
            field = value.coerceIn(inMark, endTime)
            time = time.coerceIn(inMark, field)
        }

    /** The replayed time, in [inMark, outMark]. */
    var time: Double = startTime
        private set

    var playing = true

    /** Playback speed, from [REPLAY_MIN_SPEED] to [REPLAY_MAX_SPEED]. */
    var speed: Float = 1f
        set(value) {
            field = value.coerceIn(REPLAY_MIN_SPEED, REPLAY_MAX_SPEED)
        }

    /** Plays backwards from the current time toward [inMark]. */
    var reverse = false

    /** Moves the time to [seconds] (scrub), clamped to the marks. */
    fun seek(seconds: Double) {
        time = seconds.coerceIn(inMark, outMark)
    }

    /** Advances the time by [dt] wall seconds at [speed]; playback stops at a mark. */
    fun advance(dt: Float) {
        if (!playing) return
        val step = dt.toDouble() * speed * (if (reverse) -1.0 else 1.0)
        val next = time + step
        time = next.coerceIn(inMark, outMark)
        val reachedMark = if (reverse) next <= inMark else next >= outMark
        if (reachedMark) playing = false
    }

    /** Applies every track at [time]: the two recorded frames around it and the fraction between them. */
    fun apply(scene: Scene) {
        val a = buffer.frameAt(time)
        if (a < 0) return
        val b = if (a < buffer.lastFrame) a + 1 else a
        val ta = buffer.timeOf(a)
        val tb = buffer.timeOf(b)
        val alpha = if (tb > ta) ((time - ta) / (tb - ta)).toFloat().coerceIn(0f, 1f) else 0f
        val tracks = buffer.tracks
        for (i in tracks.indices) tracks[i].apply(scene, a, b, alpha)
    }

    internal fun enter(scene: Scene) {
        buffer.tracks.forEach { it.enterReplay(scene) }
        apply(scene)
    }

    internal fun exit(scene: Scene) {
        buffer.tracks.forEach { it.exitReplay(scene) }
    }
}

const val REPLAY_MIN_SPEED = 0.25f
const val REPLAY_MAX_SPEED = 2f
