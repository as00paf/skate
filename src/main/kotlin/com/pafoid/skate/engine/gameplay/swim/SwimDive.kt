package com.pafoid.skate.engine.gameplay.swim

import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.gameplay.traversal.MoveClip
import com.pafoid.skate.engine.gameplay.traversal.MoveClips
import org.joml.Vector3f

/**
 * The dive-in's arc (GPL-69, GPL-29 §3): a running jump that lands in deep water follows the root movement of the
 * `swim_dive_in` clip from its highest point (the body is already in the air when it reaches the water) to its end.
 * The clip's path is in its own frame (+Z forward); the dive turns it to the entry heading.
 */
object SwimDive {
    /**
     * The built-in arc, with `swim_dive_in`'s measurements (1.2 s, 4.04 m forward, 1.6 m down, highest at a quarter),
     * when no clip loads: steady forward, a parabola up and down.
     */
    val FALLBACK: MoveClip = MoveClip(
        "swim_dive_in", 1.2f,
        (0..MoveClips.POINTS).map { i ->
            val u = i.toFloat() / MoveClips.POINTS
            WarpPoint(1.2f * u, Vector3f(0f, 0.2f - 3.2f * (u - 0.25f) * (u - 0.25f), 4.04f * u))
        },
        emptyList(),
    )

    /** Time of the arc's highest point in [clip] (s): the dive follows the clip from there. */
    fun apexTime(clip: MoveClip): Float = clip.path.maxByOrNull { it.position.y }?.time ?: 0f

    /** How long the dive lasts in the water (s): from the apex to the clip's end. */
    fun length(clip: MoveClip): Float = (clip.duration - apexTime(clip)).coerceAtLeast(0f)

    /**
     * The dive's velocity [time] seconds after entering the water, over the next [dt] seconds, turned to [yaw]
     * radians (0 = +Z), into [out].
     */
    fun velocity(clip: MoveClip, time: Float, dt: Float, yaw: Float, out: Vector3f): Vector3f {
        val step = dt.coerceAtLeast(MIN_STEP)
        val t0 = apexTime(clip) + time
        val a = clip.at(t0.coerceAtMost(clip.duration - step).coerceAtLeast(0f))
        val b = clip.at((t0.coerceAtMost(clip.duration - step) + step).coerceAtLeast(step))
        return out.set(b).sub(a).div(step).rotateY(yaw)
    }

    private const val MIN_STEP = 1f / 120f
}
