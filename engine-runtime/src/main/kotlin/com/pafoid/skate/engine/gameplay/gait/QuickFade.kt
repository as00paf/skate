package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.LONGEST
import com.pafoid.skate.engine.animation.fadeOut
import com.pafoid.skate.engine.animation.slowDown
import org.joml.Vector3f
import kotlin.math.ceil

/**
 * A rough [com.pafoid.skate.engine.animation.PoseFade] into a looping clip: only the places of the joints fade, not the
 * turns of the bones, so that it is cheap to look at every phase. [joints] are the clip's, by phase.
 */
internal class QuickFade(joints: List<List<Vector3f>>, private val duration: Float) {
    private val phases = joints.size
    private val size = joints.first().size * AXES

    /** One phase after the other. */
    private val clip = FloatArray(phases * size) { joints[it / size][it % size / AXES][it % AXES] }
    private val sums = FloatArray(phases) { Float.POSITIVE_INFINITY }

    /** The shown joints at the next frame, and their metres per frame. */
    private val start = FloatArray(size)
    private val speed = FloatArray(size)

    /** How far the shown joints stand off the clip's, and how fast they move against them. */
    private val off = FloatArray(size)
    private val against = FloatArray(size)

    /** The clip's joints, one frame after the other. */
    private var own = FloatArray(0)

    /** [seconds] between the two poses shown, the [rate] the clip plays at and the seconds of the [blend]. */
    class Pace(val seconds: Float, val rate: Float, val blend: Float)

    /** The [count] phases that jerk the joints least on their way from [before] to [now], the best first. */
    fun best(before: Array<Vector3f>, now: Array<Vector3f>, pace: Pace, count: Int): IntArray {
        for (i in 0 until size) {
            val at = now[i / AXES][i % AXES]
            speed[i] = (at - before[i / AXES][i % AXES]) * FRAME / pace.seconds
            start[i] = at + speed[i]
        }
        val length = pace.blend * LONGEST / FRAME
        val frames = ceil(pace.blend * StepIn.AHEAD / FRAME).toInt() + 1
        val stay = FloatArray(frames) { fadeOut(minOf(it / length, 1f)) }
        val go = FloatArray(frames) { length * slowDown(minOf(it / length, 1f)) }
        val step = FRAME * pace.rate / duration * phases
        if (own.size < frames * size) own = FloatArray(frames * size)
        for (phase in 0 until phases step APART) sums[phase] = jerk(phase, step, stay, go)
        return IntArray(count) { _ ->
            val least = sums.indices.minBy { sums[it] }
            sums[least] = Float.POSITIVE_INFINITY
            least
        }
    }

    private fun jerk(phase: Int, step: Float, stay: FloatArray, go: FloatArray): Float {
        for (frame in stay.indices) {
            val at = phase + (frame + 1) * step
            val share = at - at.toInt()
            val from = at.toInt() % phases * size
            val to = (at.toInt() + 1) % phases * size
            for (i in 0 until size) own[frame * size + i] = clip[from + i] + (clip[to + i] - clip[from + i]) * share
        }
        for (i in 0 until size) {
            off[i] = start[i] - own[i]
            against[i] = speed[i] - (own[size + i] - own[i])
        }
        var sum = 0f
        for (frame in 2 until stay.size) {
            val bend = stay[frame] - 2f * stay[frame - 1] + stay[frame - 2]
            val turn = go[frame] - 2f * go[frame - 1] + go[frame - 2]
            val now = frame * size
            for (joint in 0 until size step AXES) {
                var square = 0f
                for (i in joint until joint + AXES) {
                    val change = own[now + i] - 2f * own[now - size + i] + own[now - 2 * size + i] +
                        off[i] * bend + against[i] * turn
                    square += change * change
                }
                sum += square * square
            }
        }
        return sum
    }

    private companion object {
        const val AXES = 3
        const val FRAME = 1f / 60f

        /** Phases from one looked at to the next. */
        const val APART = 2
    }
}
