package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.ecs.replay.ReplayPlayback

/**
 * The Replay screen's play controls over [playback], and the clip the player marks for the export. The clip does not
 * limit scrubbing: the whole recording stays reachable, and playing inside the clip stops at its end.
 */
class ReplayTransport(val playback: ReplayPlayback) {
    /** Seconds recorded. */
    val duration: Double get() = playback.endTime - playback.startTime

    /** Seconds from the start of the recording. */
    val position: Double get() = playback.time - playback.startTime

    /** The clip's start, in seconds from the start of the recording. */
    var clipStart = 0.0
        private set

    /** The clip's end, in seconds from the start of the recording. */
    var clipEnd = duration
        private set

    val clipSeconds: Double get() = clipEnd - clipStart

    private val shortestClip = minOf(MIN_CLIP_SECONDS, duration)

    /** Plays or pauses. At the end of the clip or of the recording it plays the clip again. */
    fun togglePlaying() {
        if (playback.playing) pause() else play()
    }

    fun pause() {
        playback.playing = false
    }

    private fun play() {
        val atEnd = position >= duration - EPSILON || (position - clipEnd) in -EPSILON..EPSILON
        if (atEnd) seek(clipStart)
        stopAtClipEnd()
        playback.playing = true
    }

    /** Moves to [seconds] from the start of the recording and pauses there. */
    fun scrub(seconds: Double) {
        pause()
        seek(seconds)
    }

    /** The clip starts at the current time; an end that is not after it moves to the end of the recording. */
    fun markStart() {
        clipStart = position.coerceIn(0.0, duration - shortestClip)
        if (clipSeconds < shortestClip) clipEnd = duration
        if (playback.playing) stopAtClipEnd()
    }

    /** The clip ends at the current time, where playback pauses; a start that is not before it moves to 0. */
    fun markEnd() {
        pause()
        clipEnd = position.coerceIn(shortestClip, duration)
        if (clipSeconds < shortestClip) clipStart = 0.0
    }

    /** The clip is the whole recording again. */
    fun clearMarks() {
        clipStart = 0.0
        clipEnd = duration
        if (playback.playing) stopAtClipEnd()
    }

    /** The next of [SPEEDS]; the slowest after the fastest. */
    fun nextSpeed() {
        playback.speed = SPEEDS[(SPEEDS.indexOf(playback.speed) + 1) % SPEEDS.size]
    }

    private fun stopAtClipEnd() {
        val end = if (position < clipEnd - EPSILON) clipEnd else duration
        playback.outMark = playback.startTime + end
    }

    private fun seek(seconds: Double) {
        playback.outMark = playback.endTime
        playback.seek(playback.startTime + seconds)
    }

    companion object {
        val SPEEDS = listOf(0.25f, 0.5f, 1f, 2f)
        const val MIN_CLIP_SECONDS = 0.5
        private const val EPSILON = 1e-3
    }
}
