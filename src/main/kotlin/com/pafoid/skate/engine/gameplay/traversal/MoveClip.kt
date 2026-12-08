package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.WarpLimits
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.animation.WarpWindow
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import org.joml.Vector3f
import kotlin.math.floor

/**
 * A move's root movement (GPL-61): the feet [path] in the move's own frame (they start at the origin, facing +Z, +Y
 * up), by time over [duration] seconds, with the clip's warp [windows]. Read from the clip that plays the move
 * ([MoveClips.fromAnimation]), so the body goes where the clip's body goes and the clip's authored warp windows bend
 * it onto the obstacle; a move whose clip is missing uses the built-in path with the clip's measurements
 * ([MoveClips.STEP_UP] and the others).
 */
class MoveClip(
    val name: String,
    val duration: Float,
    val path: List<WarpPoint>,
    val windows: List<WarpWindow>,
    /** A cycle (climbing): [at] goes on past [duration], each cycle adding the cycle's movement. */
    val loop: Boolean = false,
) {
    init {
        require(path.isNotEmpty()) { "a move clip needs a path" }
    }

    /** The feet, in the move's frame, at [time] seconds (unrolled past the end of a [loop]). */
    fun at(time: Float, out: Vector3f = Vector3f()): Vector3f {
        if (!loop || duration <= 0f) return out.set(MotionWarp.sample(path, time.coerceIn(0f, duration.coerceAtLeast(0f))).position)
        val cycles = floor(time / duration)
        val t = time - cycles * duration
        return out.set(travel).mul(cycles).add(MotionWarp.sample(path, t).position)
    }

    /** The whole movement of the clip (one cycle of a [loop]). */
    val travel: Vector3f get() = Vector3f(path.last().position).sub(path.first().position)

    fun window(name: String): WarpWindow? = windows.firstOrNull { it.name == name }

    /** The path in the world: started at [feet], turned to [yaw] radians about +Y (0 = +Z). */
    fun placed(feet: Vector3f, yaw: Float): List<WarpPoint> =
        path.map { p -> WarpPoint(p.time, Vector3f(p.position).rotateY(yaw).add(feet), yaw + p.yaw) }

    /**
     * The path in the world ([placed]) warped by the clip's windows so that each named window ends on its target in
     * [targets] (windows without a target play as authored), within [limits].
     */
    fun warped(feet: Vector3f, yaw: Float, targets: Map<String, Vector3f>, limits: WarpLimits): List<WarpPoint> {
        val goals = windows.mapNotNull { w -> targets[w.name]?.let { w.name to WarpPoint(w.end, Vector3f(it), yaw) } }.toMap()
        return MotionWarp.solve(placed(feet, yaw), windows.map { it.copy(yaw = false) }, goals, limits)
    }

    /** This clip with [fallback]'s windows (scaled to this clip's length) for the window names it lacks. */
    fun withWindowsOf(fallback: MoveClip): MoveClip {
        val missing = fallback.windows.filter { w -> window(w.name) == null }
        if (missing.isEmpty() || fallback.duration <= 0f) return this
        val k = duration / fallback.duration
        return MoveClip(name, duration, path, (windows + missing.map { it.copy(start = it.start * k, end = it.end * k) }).sortedBy { it.start }, loop)
    }
}

/** Where a traversal finds the clip of a move: by the clip name its state asks for (the Animator's clips in the game). */
fun interface MoveClipSource {
    /** The root movement of the clip named [animation] (null: not there or not loaded; the move uses its built-in path). */
    fun clip(animation: String, loop: Boolean): MoveClip?
}

/**
 * The clips of an animated character as a [MoveClipSource]: the first of [clips] whose name holds the asked name (as
 * `Animator.play` finds it), once loaded (it has channels), read through the [root] bone, scaled by [scale] (the
 * object's scale: model units to metres).
 */
class AnimationClipSource(
    private val clips: () -> List<Animation>,
    private val root: () -> RootBone?,
    private val scale: () -> Float = { 1f },
) : MoveClipSource {
    override fun clip(animation: String, loop: Boolean): MoveClip? {
        val clip = clips().firstOrNull { it.name.contains(animation, ignoreCase = true) }?.takeIf { it.channels.isNotEmpty() } ?: return null
        return MoveClips.fromAnimation(clip, root() ?: return null, scale(), loop)
    }
}

/** Move clips: read from an animation clip, and the built-in paths of the moves (the ANI-51 clips' measurements). */
object MoveClips {

    /** Window names (the clips' own, `MixamoParkourClips`). */
    const val TOP = "top"
    const val LEDGE = "ledge"
    const val LAND = "land"

    /** Points sampled along a clip's root movement. */
    const val POINTS = 48

    /**
     * [clip]'s root movement as a [MoveClip]: the [root] bone's translation from the clip's start (in the frame it
     * faces at the start; model units times [scale] for metres), sampled [points] times, with the clip's warp windows.
     * Null when the clip does not move [root] or has no length.
     *
     * [planar] keeps the forward and vertical movement only: the hips sway sideways and turn as the body works (up to
     * 0.5 m and 50° in the ANI-51 clips), which the body itself must not do; the move's heading is the obstacle's.
     */
    fun fromAnimation(clip: Animation, root: RootBone, scale: Float = 1f, loop: Boolean = false, planar: Boolean = true, points: Int = POINTS): MoveClip? {
        if (clip.duration <= 0f) return null
        val track = RootTrack.of(clip, root.name) ?: return null
        val settings = RootMotionSettings(enabled = true, horizontal = true, vertical = true, yaw = true)
        val delta = RootDelta()
        val path = (0..points).map { i ->
            val t = clip.duration * i / points
            RootMotion.extract(track, root, settings, 0f, t, false, delta)
            val p = Vector3f(delta.translation).mul(scale)
            if (planar) WarpPoint(t, p.setComponent(0, 0f)) else WarpPoint(t, p, delta.yaw)
        }
        return MoveClip(clip.name, clip.duration, path, clip.warpWindows, loop)
    }

    /**
     * A built-in path through [keys] (fraction of [duration], then x, y, z in metres), eased between keys, so a move
     * plays without its clip.
     */
    fun keyed(name: String, duration: Float, keys: List<Pair<Float, Vector3f>>, windows: List<WarpWindow> = emptyList(), loop: Boolean = false): MoveClip {
        val path = (0..POINTS).map { i ->
            val u = i.toFloat() / POINTS
            val k = keys.indexOfLast { it.first <= u }.coerceIn(0, keys.size - 1)
            val p = if (k >= keys.size - 1) Vector3f(keys.last().second) else {
                val (u0, a) = keys[k]
                val (u1, b) = keys[k + 1]
                val s = if (loop) (u - u0) / (u1 - u0) else MotionWarp.ease((u - u0) / (u1 - u0))
                Vector3f(a).lerp(b, s)
            }
            WarpPoint(duration * u, p)
        }
        return MoveClip(name, duration, path, windows.map { it.copy(start = it.start * duration, end = it.end * duration) }, loop)
    }

    private fun v(x: Float, y: Float, z: Float) = Vector3f(x, y, z)
    private fun window(name: String, start: Float, end: Float) = WarpWindow(name, start, end, horizontal = true, vertical = true, yaw = false)

    /** StepUp: onto a 0.56 m step in 1.4 s, up from 40 to 80 %, 1.06 m forward; "top" lands the feet on the tread. */
    val STEP_UP: MoveClip get() = keyed(
        "step_up", 1.4f,
        listOf(0f to v(0f, 0f, 0f), 0.35f to v(0f, 0f, 0.25f), 0.8f to v(0f, 0.56f, 0.88f), 1f to v(0f, 0.56f, 1.04f)),
        listOf(window(TOP, 0.3f, 0.85f)),
    )

    /**
     * Sprint To Wall Climb: up a 2 m wall onto its top in 1.8 s, 2.9 m forward; the foot hits the wall at 25 %, the
     * hands reach the edge at 45 % ("ledge"), standing on the top at 90 % ("top").
     */
    val WALL_RUN: MoveClip get() = keyed(
        "wall_run_climb", 1.8f,
        listOf(0f to v(0f, 0f, 0f), 0.2f to v(0f, 0f, 1.5f), 0.45f to v(0f, 1.1f, 2.4f), 0.8f to v(0f, 1.97f, 2.81f), 0.9f to v(0f, 2f, 2.92f), 1f to v(0f, 2f, 2.98f)),
        listOf(window(LEDGE, 0.1f, 0.45f), window(TOP, 0.45f, 0.9f)),
    )

    /** Braced Hang Drop: a pull up, the hands leave at 30 % ("land" starts), 0.9 m lower at 60 %; 1.7 s. */
    val DROP: MoveClip get() = keyed(
        "ledge_drop", 1.7f,
        listOf(0f to v(0f, 0f, 0f), 0.2f to v(0f, 0.14f, -0.17f), 0.3f to v(0f, 0.12f, -0.2f), 0.6f to v(0f, -0.88f, -0.32f), 1f to v(0f, -0.67f, -0.3f)),
        listOf(window(LAND, 0.3f, 0.6f)),
    )

    /** Climbing Up / Down Wall: 1.15 m per 2 s cycle. */
    val WALL_UP: MoveClip get() = keyed("wall_up", 2f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, 1.15f, 0f)), loop = true)
    val WALL_DOWN: MoveClip get() = keyed("wall_down", 2f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, -1.15f, 0f)), loop = true)

    /** Climbing Ladder: 0.46 m per 0.77 s cycle. */
    val LADDER: MoveClip get() = keyed("ladder", 0.77f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, 0.46f, 0f)), loop = true)
}
