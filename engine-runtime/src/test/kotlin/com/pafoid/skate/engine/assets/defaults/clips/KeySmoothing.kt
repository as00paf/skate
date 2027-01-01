package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkKey
import com.pafoid.skate.engine.animation.edit.SkTrack
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Averages every track over the time around each new key; the first and last pose stay. */
object KeySmoothing {
    /** Also the seconds the average reaches: a Gaussian with this deviation. */
    private const val SPACING = 1f / 60f
    private const val PER_DEVIATION = 4
    private const val REACH = 3 * PER_DEVIATION

    private val shares = (-REACH..REACH)
        .associateWith { exp(-0.5f * (it.toFloat() / PER_DEVIATION) * (it.toFloat() / PER_DEVIATION)) }
        .let { all -> all.mapValues { it.value / all.values.sum() } }

    fun smooth(clip: SkClip): SkClip = clip.mapTracks { if (it.keys.size < 2) it else smooth(it, clip.duration) }

    private fun smooth(track: SkTrack, duration: Float): SkTrack {
        val turns = track.path == AnimationPath.ROTATION
        val keys = if (turns) sameSide(track.keys) else track.keys
        val count = (duration / SPACING).roundToInt().coerceAtLeast(1)
        return track.copy(keys = (0..count).map { i ->
            val time = duration * i / count
            val sum = FloatArray(keys.first().value.size)
            for ((step, share) in shares) {
                val value = mirrored(keys, time + step * SPACING / PER_DEVIATION, duration)
                for (n in sum.indices) sum[n] += value[n] * share
            }
            val length = if (turns) sqrt(sum.fold(0f) { all, v -> all + v * v }) else 1f
            keys.first().copy(time = time, value = sum.map { it / length })
        })
    }

    /** A quaternion and its negative are the same turn, but have no average. */
    private fun sameSide(keys: List<SkKey>): List<SkKey> = keys.drop(1).runningFold(keys.first()) { last, key ->
        val dot = last.value.zip(key.value) { a, b -> a * b }.sum()
        if (dot < 0f) key.copy(value = key.value.map { -it }) else key
    }

    /** Past an end the movement goes on as it came, so that the average there is the end itself. */
    private fun mirrored(keys: List<SkKey>, time: Float, duration: Float): List<Float> {
        if (time in 0f..duration) return at(keys, time)
        val end = if (time < 0f) 0f else duration
        return at(keys, end).zip(at(keys, 2f * end - time)) { a, b -> 2f * a - b }
    }

    private fun at(keys: List<SkKey>, time: Float): List<Float> {
        val next = keys.indexOfFirst { it.time > time }
        if (next <= 0) return (if (next == 0) keys.first() else keys.last()).value
        val (a, b) = keys[next - 1] to keys[next]
        val share = (time - a.time) / (b.time - a.time)
        return a.value.zip(b.value) { from, to -> from + (to - from) * share }
    }
}
