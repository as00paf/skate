package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Quaternionf
import kotlin.math.sqrt

internal const val POSE_STRIDE = 10
internal const val NO_FRAME = Long.MIN_VALUE

/** A ring of per-entity pose records, and per frame slot its records and whether it is a keyframe. */
internal class PoseRecords(private val frames: Int, private val capacity: Int) {
    private val entity = IntArray(capacity)
    private val pose = FloatArray(capacity * POSE_STRIDE)
    private var next = 0L

    private val owner = LongArray(frames) { NO_FRAME }
    private val start = LongArray(frames)
    private val count = IntArray(frames)
    private val key = BooleanArray(frames)
    private var frameStart = 0L

    val written: Long get() = next

    val memoryBytes: Long get() = capacity * (4L + POSE_STRIDE * 4L) + frames * (8L + 8L + 4L + 1L)

    fun begin(frame: Long, isKey: Boolean) {
        val slot = slot(frame)
        frameStart = next
        owner[slot] = frame
        start[slot] = next
        key[slot] = isKey
        count[slot] = 0
    }

    /** Appends a record to the frame being written; false when the frame alone would fill the whole ring. */
    fun add(index: Int, values: FloatArray): Boolean {
        if (next - frameStart >= capacity) return false
        val at = (next % capacity).toInt()
        entity[at] = index
        values.copyInto(pose, at * POSE_STRIDE)
        next++
        return true
    }

    fun end(frame: Long) {
        count[slot(frame)] = (next - frameStart).toInt()
    }

    fun isKey(frame: Long): Boolean = key[slot(frame)]

    /** The first frame from [from] to [frame] that is a keyframe with all its records still in the ring. */
    fun firstIntactKey(from: Long, frame: Long): Long {
        val oldestRecord = next - capacity
        var f = from
        while (f <= frame) {
            val slot = slot(f)
            if (owner[slot] == f && start[slot] >= oldestRecord && key[slot]) return f
            f++
        }
        return f
    }

    /** Copies the records of [frame] into [poses] and marks those entities in [has]. */
    fun rollInto(frame: Long, poses: FloatArray, has: BooleanArray) {
        val slot = slot(frame)
        if (owner[slot] != frame) return
        for (r in 0 until count[slot]) {
            val at = ((start[slot] + r) % capacity).toInt()
            val index = entity[at]
            pose.copyInto(poses, index * POSE_STRIDE, at * POSE_STRIDE, at * POSE_STRIDE + POSE_STRIDE)
            has[index] = true
        }
    }

    fun clear() {
        next = 0
        owner.fill(NO_FRAME)
    }

    private fun slot(frame: Long): Int = (frame % frames).toInt()
}

internal fun readPose(transform: Transform, out: FloatArray) {
    val t = transform.translation
    val q = transform.orientation
    val s = transform.scale
    out[0] = t.x
    out[1] = t.y
    out[2] = t.z
    out[3] = q.x()
    out[4] = q.y()
    out[5] = q.z()
    out[6] = q.w()
    out[7] = s.x
    out[8] = s.y
    out[9] = s.z
}

internal fun writePose(transform: Transform, pose: FloatArray, scratch: Quaternionf) {
    transform.translation.set(pose[0], pose[1], pose[2])
    transform.setOrientation(scratch.set(pose[3], pose[4], pose[5], pose[6]))
    transform.scale.set(pose[7], pose[8], pose[9])
}

internal fun samePose(poses: FloatArray, base: Int, values: FloatArray): Boolean {
    for (k in 0 until POSE_STRIDE) if (poses[base + k] != values[k]) return false
    return true
}

/**
 * Writes into [out] the pose at [base] between [from] and [to] at [t]: linear translation and scale, normalized-lerp
 * rotation along the shorter arc.
 */
internal fun blendPose(from: FloatArray, to: FloatArray, base: Int, t: Float, out: FloatArray) {
    for (k in 0 until 3) out[k] = lerp(from[base + k], to[base + k], t)
    for (k in 7 until POSE_STRIDE) out[k] = lerp(from[base + k], to[base + k], t)
    var dot = 0f
    for (k in 3 until 7) dot += from[base + k] * to[base + k]
    val sign = if (dot < 0f) -1f else 1f
    var length = 0f
    for (k in 3 until 7) {
        val v = lerp(from[base + k], to[base + k] * sign, t)
        out[k] = v
        length += v * v
    }
    val inv = if (length > 0f) 1f / sqrt(length) else 1f
    for (k in 3 until 7) out[k] *= inv
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
