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
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.floor

/**
 * The feet [path] in the move's own frame (origin start, facing +Z), with the clip's warp [windows]. Read from the
 * clip that plays the move, so the body goes where the clip's body goes; a missing clip uses a built-in path.
 */
class MoveClip(
    val name: String,
    val duration: Float,
    val path: List<WarpPoint>,
    val windows: List<WarpWindow>,
    /** [at] goes on past [duration], each cycle adding the cycle's movement. */
    val loop: Boolean = false,
    /** Metres to the side in one cycle, left out of [path]. */
    val sideTravel: Float = 0f,
) {
    /** Null when the clip has no hands to hold with. */
    var hands: ClipHands? = null
        internal set

    init {
        require(path.isNotEmpty()) { "a move clip needs a path" }
    }

    /** Unrolled past the end of a [loop]. */
    fun at(time: Float, out: Vector3f = Vector3f()): Vector3f {
        if (!loop || duration <= 0f) return out.set(MotionWarp.sample(path, time.coerceIn(0f, duration.coerceAtLeast(0f))).position)
        val cycles = floor(time / duration)
        val t = time - cycles * duration
        return out.set(travel).mul(cycles).add(MotionWarp.sample(path, t).position)
    }

    /** One cycle of a [loop]. */
    val travel: Vector3f get() = Vector3f(path.last().position).sub(path.first().position)

    fun window(name: String): WarpWindow? = windows.firstOrNull { it.name == name }

    /**
     * The part of the clip that shows [state], in seconds: a vault without its run-up and its run-out, the jump and the
     * catch of a ledge grab; the whole clip for the other moves, and for a clip without the windows that say it.
     */
    fun part(state: TraversalState): ClosedFloatingPointRange<Float> {
        val first = window(if (state == TraversalState.VAULT) VaultPlanner.PLANT else MoveClips.LEDGE)
        val last = if (state == TraversalState.VAULT) window(VaultPlanner.LAND) else first
        val cut = state == TraversalState.VAULT || state == TraversalState.GRAB
        return if (cut && first != null && last != null) first.start..last.end else 0f..duration
    }

    /** From where the clip has only [metres] left to climb; the whole clip when it never climbs that much. */
    fun lastRise(metres: Float): ClosedFloatingPointRange<Float> {
        val from = path.last().position.y - metres
        return (path.firstOrNull { it.position.y >= from }?.time ?: 0f)..duration
    }

    /** Only [part] of the clip, from the origin, in [seconds]. */
    fun fitted(part: ClosedFloatingPointRange<Float>, seconds: Float): MoveClip {
        val from = part.start
        val pace = seconds / (part.endInclusive - from).coerceAtLeast(MIN_SECONDS)
        val origin = at(from)
        val points = (0..MoveClips.POINTS).map { i ->
            val t = from + (part.endInclusive - from) * i / MoveClips.POINTS
            WarpPoint((t - from) * pace, at(t).sub(origin))
        }
        val inside = windows.map { it.copy(start = (it.start - from) * pace, end = (it.end - from) * pace) }
        return MoveClip(name, seconds, points, inside)
    }

    /** [yaw] radians about +Y, 0 = +Z. */
    fun placed(feet: Vector3f, yaw: Float): List<WarpPoint> =
        path.map { p -> WarpPoint(p.time, Vector3f(p.position).rotateY(yaw).add(feet), yaw + p.yaw) }

    /** Windows without a target play as authored. */
    fun warped(feet: Vector3f, yaw: Float, targets: Map<String, Vector3f>, limits: WarpLimits): List<WarpPoint> {
        val goals = windows.mapNotNull { w -> targets[w.name]?.let { w.name to WarpPoint(w.end, Vector3f(it), yaw) } }.toMap()
        return MotionWarp.solve(placed(feet, yaw), windows.map { it.copy(yaw = false) }, goals, limits)
    }

    /** Scaled to this clip's length, for the window names it lacks. */
    fun withWindowsOf(fallback: MoveClip): MoveClip {
        val missing = fallback.windows.filter { w -> window(w.name) == null }
        if (missing.isEmpty() || fallback.duration <= 0f) return this
        val k = duration / fallback.duration
        val scaled = missing.map { it.copy(start = it.start * k, end = it.end * k) }
        return MoveClip(name, duration, path, (windows + scaled).sortedBy { it.start }, loop, sideTravel)
    }

    private companion object {
        const val MIN_SECONDS = 1e-3f
    }
}

fun interface MoveClipSource {
    /** Null: not there or not loaded; the move uses its built-in path. */
    fun clip(animation: String, loop: Boolean): MoveClip?
}

/** Matches names as `Animator.play` does, once loaded; [scale] turns model units into metres. */
class AnimationClipSource(
    private val clips: () -> List<Animation>,
    private val root: () -> RootBone?,
    private val scale: () -> Float = { 1f },
    private val skeleton: () -> Skeleton? = { null },
) : MoveClipSource {
    override fun clip(animation: String, loop: Boolean): MoveClip? {
        val clip = clips().firstOrNull { it.name.contains(animation, ignoreCase = true) }?.takeIf { it.channels.isNotEmpty() } ?: return null
        val move = MoveClips.fromAnimation(clip, root() ?: return null, scale(), loop)
        move?.hands = skeleton()?.let { ClipHands.of(clip, it, scale()) }
        return move
    }
}

/** Where a clip's own hands are, before IK. */
class ClipHands private constructor(
    private val clip: Animation,
    private val skeleton: Skeleton,
    private val hands: List<Int>,
    private val scale: Float,
) {
    private val parents = IkPass.parentsOf(skeleton)
    private val locals = Array(skeleton.boneCount) { skeleton.bones[it]?.localTransform ?: Matrix4f() }
    private val moved = clip.channels.map { it.targetNodeName }.toSet()

    /** Halfway between both hands, in metres from the character's origin, seen as it faces +Z. */
    fun middle(time: Float, out: Vector3f = Vector3f()): Vector3f {
        skeleton.getAllBones().forEach { bone ->
            if (bone.name in moved) bone.localTransform.identity() else bone.localTransform.set(bone.bindLocalTransform)
        }
        clip.update(time, skeleton)
        out.zero()
        hands.forEach { out.add(IkSolvers.globalOf(parents, locals, it).getTranslation(Vector3f())) }
        return out.mul(scale / hands.size)
    }

    companion object {
        /** Null when [skeleton] lacks a hand. It poses its own copy of it. */
        fun of(clip: Animation, skeleton: Skeleton, scale: Float = 1f): ClipHands? {
            val bones = TraversalGoals.limbBones(skeleton)
            val hands = listOfNotNull(bones[TraversalGoals.LEFT_HAND], bones[TraversalGoals.RIGHT_HAND])
            return if (hands.size == 2) ClipHands(clip, skeleton.copy(), hands, scale) else null
        }
    }
}

/** Built-in paths carry the measurements of the shipped parkour clips. */
object MoveClips {

    /** The clips' own window names (`MixamoParkourClips`). */
    const val TOP = "top"
    const val LEDGE = "ledge"
    const val LAND = "land"

    const val POINTS = 48

    /**
     * Null when the clip does not move [root] or has no length. [planar] keeps forward and vertical movement only: the
     * hips sway sideways and turn as the body works (up to 0.5 m and 50°), which the body itself must not do.
     */
    fun fromAnimation(clip: Animation, root: RootBone, scale: Float = 1f, loop: Boolean = false, planar: Boolean = true, points: Int = POINTS): MoveClip? {
        if (clip.duration <= 0f) return null
        val track = RootTrack.of(clip, root.name) ?: return null
        val settings = RootMotionSettings(enabled = true, horizontal = true, vertical = true, yaw = true)
        val delta = RootDelta()
        var side = 0f
        val path = (0..points).map { i ->
            val t = clip.duration * i / points
            RootMotion.extract(track, root, settings, 0f, t, false, delta)
            val p = Vector3f(delta.translation).mul(scale)
            side = p.x
            if (planar) WarpPoint(t, p.setComponent(0, 0f)) else WarpPoint(t, p, delta.yaw)
        }
        return MoveClip(clip.name, clip.duration, path, clip.warpWindows, loop, side)
    }

    /** [keys] are a fraction of [duration], then x, y, z in metres, eased between keys. */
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

    /** StepUp: onto a 0.56 m step in 1.4 s, up from 40 to 80 %, 1.06 m forward. */
    val STEP_UP: MoveClip get() = keyed(
        "step_up", 1.4f,
        listOf(0f to v(0f, 0f, 0f), 0.35f to v(0f, 0f, 0.25f), 0.8f to v(0f, 0.56f, 0.88f), 1f to v(0f, 0.56f, 1.04f)),
        listOf(window(TOP, 0.3f, 0.85f)),
    )

    /** Up a 2 m wall in 1.8 s, 2.9 m forward; hands on the edge at 45 % ("ledge"), standing on top at 90 % ("top"). */
    val WALL_RUN: MoveClip get() = keyed(
        "wall_run_climb", 1.8f,
        listOf(0f to v(0f, 0f, 0f), 0.2f to v(0f, 0f, 1.5f), 0.45f to v(0f, 1.1f, 2.4f), 0.8f to v(0f, 1.97f, 2.81f), 0.9f to v(0f, 2f, 2.92f), 1f to v(0f, 2f, 2.98f)),
        listOf(window(LEDGE, 0.1f, 0.45f), window(TOP, 0.45f, 0.9f)),
    )

    /** The hands leave at 30 % ("land" starts), 0.9 m lower at 60 %; 1.7 s. */
    val DROP: MoveClip get() = keyed(
        "ledge_drop", 1.7f,
        listOf(0f to v(0f, 0f, 0f), 0.2f to v(0f, 0.14f, -0.17f), 0.3f to v(0f, 0.12f, -0.2f), 0.6f to v(0f, -0.88f, -0.32f), 1f to v(0f, -0.67f, -0.3f)),
        listOf(window(LAND, 0.3f, 0.6f)),
    )

    /** 1.15 m per 2 s cycle. */
    val WALL_UP: MoveClip get() = keyed("wall_up", 2f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, 1.15f, 0f)), loop = true)
    val WALL_DOWN: MoveClip get() = keyed("wall_down", 2f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, -1.15f, 0f)), loop = true)

    /** 0.55 m per 0.6 s cycle. */
    val POLE: MoveClip get() = keyed("pole_climb", 0.6f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, 0.55f, 0f)), loop = true)

    /** 0.46 m per 0.77 s cycle. */
    val LADDER: MoveClip get() = keyed("ladder", 0.77f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, 0.46f, 0f)), loop = true)
}
