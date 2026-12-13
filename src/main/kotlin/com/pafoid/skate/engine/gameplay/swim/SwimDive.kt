package com.pafoid.skate.engine.gameplay.swim

import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.gameplay.traversal.MoveClip
import com.pafoid.skate.engine.gameplay.traversal.MoveClips
import org.joml.Vector3f

/** Follows `swim_dive_in`'s root movement from its highest point: the body is already in the air when it reaches the water. */
object SwimDive {
    /** `swim_dive_in`'s measurements (1.2 s, 4.04 m forward, 1.6 m down, highest at a quarter), for when no clip loads. */
    val FALLBACK: MoveClip = MoveClip(
        "swim_dive_in", 1.2f,
        (0..MoveClips.POINTS).map { i ->
            val u = i.toFloat() / MoveClips.POINTS
            WarpPoint(1.2f * u, Vector3f(0f, 0.2f - 3.2f * (u - 0.25f) * (u - 0.25f), 4.04f * u))
        },
        emptyList(),
    )

    fun apexTime(clip: MoveClip): Float = clip.path.maxByOrNull { it.position.y }?.time ?: 0f

    fun length(clip: MoveClip): Float = (clip.duration - apexTime(clip)).coerceAtLeast(0f)

    /** [yaw] radians, 0 = +Z. */
    fun velocity(clip: MoveClip, time: Float, dt: Float, yaw: Float, out: Vector3f): Vector3f {
        val step = dt.coerceAtLeast(MIN_STEP)
        val t0 = apexTime(clip) + time
        val a = clip.at(t0.coerceAtMost(clip.duration - step).coerceAtLeast(0f))
        val b = clip.at((t0.coerceAtMost(clip.duration - step) + step).coerceAtLeast(step))
        return out.set(b).sub(a).div(step).rotateY(yaw)
    }

    private const val MIN_STEP = 1f / 120f
}
