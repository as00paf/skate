package com.pafoid.skate.engine.gameplay

import kotlinx.serialization.Serializable
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.pow

/**
 * A short shaped move of an object away from its pose and back (a board flicked in a trick, a camera step). Values are
 * at the peak, in the object's own frame (+Z forward, +Y up, metres), scaled by [strength].
 */
@Serializable
data class FlickProfile(
    var strength: Float = 1f,
    /** 0 or less lasts the action's own time (a board trick's air time). */
    var durationSec: Float = 0.3f,
    /** 0 peaks at once, 1 at the end. */
    var peak: Float = 0.3f,
    /** 1 even, above 1 fast at first then slow (a flick, then the catch). */
    var snap: Float = 1f,
    var lift: Float = 0f,
    var forward: Float = 0f,
    var side: Float = 0f,
    /** Front (+Z) tips up. */
    var pitchDeg: Float = 0f,
    /** Around +Y, to the left. */
    var yawDeg: Float = 0f,
    /** Around the forward axis, +X side up. */
    var rollDeg: Float = 0f,
    /** Starts again while its action goes on (a step rhythm). */
    var repeat: Boolean = false,
)

object Flick {

    /** 0 at both ends, 1 at the peak. */
    fun envelope(profile: FlickProfile, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        val peak = profile.peak.coerceIn(0f, 1f)
        return when {
            p < peak -> smooth(p / peak)
            peak >= 1f -> 1f
            else -> smooth((1f - p) / (1f - peak))
        }
    }

    /** Even at 1, front-loaded above 1, back-loaded below. */
    fun timing(snap: Float, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return 1f - (1f - p).pow(snap.coerceAtLeast(MIN_SNAP))
    }

    /** Front up is a negative turn around X (+Z toward +Y). */
    fun pose(profile: FlickProfile, progress: Float, offset: Vector3f, rotation: Quaternionf) {
        val e = envelope(profile, progress) * profile.strength
        offset.set(profile.side * e, profile.lift * e, profile.forward * e)
        rotation.rotationYXZ(
            Math.toRadians((profile.yawDeg * e).toDouble()).toFloat(),
            Math.toRadians((-profile.pitchDeg * e).toDouble()).toFloat(),
            Math.toRadians((profile.rollDeg * e).toDouble()).toFloat(),
        )
    }

    /** Cap when the action gives no time of its own. */
    const val FALLBACK_SEC = 0.3f

    private const val MIN_SNAP = 0.05f

    private fun smooth(x: Float): Float = x * x * (3f - 2f * x)
}

/** Not saved. */
class FlickPlayback {

    var profile: FlickProfile? = null
        private set

    var time: Float = 0f
        private set

    var length: Float = 0f
        private set

    val playing: Boolean get() = profile != null

    val progress: Float get() = if (playing && length > 0f) (time / length).coerceIn(0f, 1f) else 0f

    /** Lasts [FlickProfile.durationSec], else [actionSec] when that is 0 or less, else [Flick.FALLBACK_SEC]. */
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

    /** True when it ended in this step. */
    fun advance(dt: Float): Boolean {
        if (!playing) return false
        time += dt
        if (time < length) return false
        stop()
        return true
    }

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
