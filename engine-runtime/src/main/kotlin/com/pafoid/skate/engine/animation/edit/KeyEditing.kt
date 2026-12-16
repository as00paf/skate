package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

/** Every function returns a new track or clip; inputs are never mutated. */
object KeyEditing {
    /** Seconds. */
    const val TIME_EPSILON = 1e-4f

    /** Replaces an existing key at the same time. */
    fun insertKey(track: SkTrack, time: Float, value: FloatArray, mode: TangentMode = TangentMode.AUTO): SkTrack {
        require(value.size == track.components) { "${track.path} keys need ${track.components} values, got ${value.size}" }
        val v = if (track.path == AnimationPath.ROTATION) QuatMath.normalize(value.copyOf()) else value
        val key = SkKey(time.coerceAtLeast(0f), v.toList(), mode)
        val kept = track.keys.filter { abs(it.time - key.time) > TIME_EPSILON }
        return track.copy(keys = (kept + key).sortedBy { it.time })
    }

    fun removeKeys(track: SkTrack, indices: Set<Int>): SkTrack =
        track.copy(keys = track.keys.filterIndexed { i, _ -> i !in indices })

    fun setValue(track: SkTrack, index: Int, value: FloatArray): SkTrack {
        require(value.size == track.components) { "${track.path} keys need ${track.components} values" }
        return track.copy(keys = track.keys.toMutableList().also { it[index] = it[index].copy(value = value.toList()) })
    }

    /** [TangentMode.FREE] and [TangentMode.BROKEN] store the given tangents (default: the current ones). */
    fun setTangents(track: SkTrack, index: Int, mode: TangentMode, inTangent: FloatArray? = null, outTangent: FloatArray? = null): SkTrack {
        val current = if (mode.stored) Tangents.resolve(track)[index] else null
        val key = track.keys[index].copy(
            tangentMode = mode,
            inTangent = if (mode.stored) (inTangent ?: current!!.inTangent).toList() else null,
            outTangent = if (mode.stored) (outTangent ?: current!!.outTangent).toList() else null,
        )
        return track.copy(keys = track.keys.toMutableList().also { it[index] = key })
    }

    /** Exactly as the runtime sampler plays it. */
    fun sample(track: SkTrack, time: Float): FloatArray = sample(SkAnimFormat.toSampler(track), track.path, time)

    internal fun sample(sampler: AnimationSampler, path: AnimationPath, time: Float): FloatArray =
        if (path == AnimationPath.ROTATION) QuatMath.toRow(Quaternionf().also { sampler.sampleQuaternionf(time, it) })
        else Vector3f().also { sampler.sampleVector3f(time, it) }.let { floatArrayOf(it.x, it.y, it.z) }

    fun addEvent(clip: SkClip, event: SkEvent): SkClip =
        clip.copy(events = (clip.events + event.copy(time = event.time.coerceIn(0f, clip.duration))).sortedBy { it.time })

    fun removeEvent(clip: SkClip, index: Int): SkClip = clip.copy(events = clip.events.filterIndexed { i, _ -> i != index })

    fun moveEvent(clip: SkClip, index: Int, time: Float): SkClip {
        val moved = clip.events[index].copy(time = time.coerceIn(0f, clip.duration))
        return clip.copy(events = clip.events.toMutableList().also { it[index] = moved }.sortedBy { it.time })
    }
}
