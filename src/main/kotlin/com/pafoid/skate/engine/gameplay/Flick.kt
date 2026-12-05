package com.pafoid.skate.engine.gameplay

import kotlinx.serialization.Serializable
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.pow

/**
 * A flick (GPL-46): a short, shaped move of an object away from its pose and back, such as a board popped and flicked
 * in a trick or a camera's step while walking. Values are at the peak, in the object's own frame (+Z forward, +Y up)
 * and scaled by [strength]; the move rises to them by [peak] and settles back by the end. Pure tuning, edited in the
 * inspector wherever a component holds one.
 */
@Serializable
data class FlickProfile(
    /** Scales the whole move (0 turns it off, 2 doubles it). */
    var strength: Float = 1f,
    /** Seconds the flick lasts; 0 or less lasts the action's own time (a board trick's air time). */
    var durationSec: Float = 0.3f,
    /** When the move peaks, from 0 (at once) to 1 (at the end). */
    var peak: Float = 0.3f,
    /** Timing of a turn driven by the flick: 1 even, above 1 fast at first then slow (a flick, then the catch). */
    var snap: Float = 1f,
    /** Meters up (+Y) at the peak. */
    var lift: Float = 0f,
    /** Meters forward (+Z) at the peak. */
    var forward: Float = 0f,
    /** Meters sideways (+X) at the peak. */
    var side: Float = 0f,
    /** Degrees the front (+Z) tips up at the peak. */
    var pitchDeg: Float = 0f,
    /** Degrees turned left (around +Y) at the peak. */
    var yawDeg: Float = 0f,
    /** Degrees rolled around the forward axis (+X side up) at the peak. */
    var rollDeg: Float = 0f,
    /** Starts again when it ends while its action goes on (a step rhythm while walking). */
    var repeat: Boolean = false,
)

/** The math of a [FlickProfile]: no ECS, window or GL. */
object Flick {

    /** How far into the move [profile] is at [progress] (0..1): 0 at both ends, 1 at its peak, smooth in between. */
    fun envelope(profile: FlickProfile, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        val peak = profile.peak.coerceIn(0f, 1f)
        return when {
            p < peak -> smooth(p / peak)
            peak >= 1f -> 1f
            else -> smooth((1f - p) / (1f - peak))
        }
    }

    /** [progress] (0..1) of a turn timed by [snap]: even at 1, front-loaded above 1, back-loaded below. Ends at 1. */
    fun timing(snap: Float, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return 1f - (1f - p).pow(snap.coerceAtLeast(MIN_SNAP))
    }

    /** [profile]'s offset (meters) and rotation at [progress] (0..1), in the object's own frame, into [offset] and [rotation]. */
    fun pose(profile: FlickProfile, progress: Float, offset: Vector3f, rotation: Quaternionf) {
        val e = envelope(profile, progress) * profile.strength
        offset.set(profile.side * e, profile.lift * e, profile.forward * e)
        // Front up: +Z toward +Y is a negative turn around X.
        rotation.rotationYXZ(
            Math.toRadians((profile.yawDeg * e).toDouble()).toFloat(),
            Math.toRadians((-profile.pitchDeg * e).toDouble()).toFloat(),
            Math.toRadians((profile.rollDeg * e).toDouble()).toFloat(),
        )
    }

    /** No flick takes longer than this when its action gives no time of its own. */
    const val FALLBACK_SEC = 0.3f

    private const val MIN_SNAP = 0.05f

    private fun smooth(x: Float): Float = x * x * (3f - 2f * x)
}

/** One flick being played: [play] starts it, [advance] moves it on, [pose] reads it. Not saved. */
class FlickPlayback {

    /** The flick being played, null when none. */
    var profile: FlickProfile? = null
        private set

    /** Seconds since [play]. */
    var time: Float = 0f
        private set

    /** Seconds the current flick lasts. */
    var length: Float = 0f
        private set

    val playing: Boolean get() = profile != null

    /** 0 at the start, 1 at the end (0 when not playing). */
    val progress: Float get() = if (playing && length > 0f) (time / length).coerceIn(0f, 1f) else 0f

    /**
     * Starts [profile] from its beginning. It lasts its [FlickProfile.durationSec], or [actionSec] when that is 0 or
     * less ([Flick.FALLBACK_SEC] when neither is positive). A strength of 0 plays nothing.
     */
    fun play(profile: FlickProfile, actionSec: Float = 0f) {
        if (profile.strength == 0f) return stop()
        this.profile = profile
        time = 0f
        length = profile.durationSec.takeIf { it > 0f } ?: actionSec.takeIf { it > 0f } ?: Flick.FALLBACK_SEC
    }

    fun stop() {
        profile = null
        time = 0f
        length = 0f
    }

    /** Moves the flick on by [dt]; returns true when it ended in this step (then nothing is playing). */
    fun advance(dt: Float): Boolean {
        if (!playing) return false
        time += dt
        if (time < length) return false
        stop()
        return true
    }

    /** The pose now into [offset] and [rotation]; zero and identity when nothing plays. Returns [playing]. */
    fun pose(offset: Vector3f, rotation: Quaternionf): Boolean {
        val p = profile ?: run {
            offset.zero()
            rotation.identity()
            return false
        }
        Flick.pose(p, progress, offset, rotation)
        return true
    }
}
