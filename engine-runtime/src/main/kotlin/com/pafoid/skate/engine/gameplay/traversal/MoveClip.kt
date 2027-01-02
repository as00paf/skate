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
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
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

    /** Null when the clip has no feet to stand on. */
    var feet: ClipFeet? = null
        internal set

    /** Seconds, by name. */
    var marks: Map<String, Float> = emptyMap()
        internal set

    /** Metres from where the hips rest to where the clip starts them, seen as he faces +Z: [path] starts at 0. */
    var hipsStart: Vector3f = Vector3f()
        internal set

    /** Radians about +Y the clip has turned, at evenly spaced times; empty when it does not turn. */
    internal var headings: List<Float> = emptyList()

    /** Metres to the side the clip has gone, at evenly spaced times, which [path] leaves out; empty: none. */
    internal var sides: List<Float> = emptyList()

    /** It ends facing another way than it starts. */
    val turns: Boolean get() = abs(headings.lastOrNull() ?: 0f) > MIN_TURN

    fun mark(name: String): Float? = marks[name]

    /** How far the clip has turned its hips from its start, in radians about +Y; whole turns count. */
    fun heading(time: Float): Float = sampled(headings, time)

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
     * The part of the clip that shows [state], in seconds: the jump and the catch of a ledge grab; the whole clip for
     * the other moves, and for a clip without the window that says it.
     */
    fun part(state: TraversalState): ClosedFloatingPointRange<Float> {
        val catch = window(MoveClips.LEDGE)?.takeIf { state == TraversalState.GRAB }
        return if (catch != null) catch.start..catch.end else 0f..duration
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

        /** Radians: less is the sway of the hips. */
        const val MIN_TURN = 1.5f
    }
}

/** Metres to the side from its start, + = to his left. */
internal fun MoveClip.side(time: Float): Float = sampled(sides, time)

private fun MoveClip.sampled(values: List<Float>, time: Float): Float {
    val last = values.size - 1
    if (last < 1 || duration <= 0f) return 0f
    val at = (time / duration).coerceIn(0f, 1f) * last
    val i = at.toInt().coerceAtMost(last - 1)
    return values[i] + (values[i + 1] - values[i]) * (at - i)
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
        val bones = skeleton()
        if (move != null && bones != null) {
            move.hands = ClipHands.of(clip, bones, scale())
            move.feet = ClipFeet.of(clip, bones, scale())
        }
        return move
    }
}

/** Where [clip] puts the bones, before IK, in model units. It poses its own copy of the skeleton. */
private class ClipPose(private val clip: Animation, skeleton: Skeleton) {
    private val skeleton = skeleton.copy()
    private val parents = IkPass.parentsOf(this.skeleton)
    private val locals = Array(skeleton.boneCount) { this.skeleton.bones[it]?.localTransform ?: Matrix4f() }
    private val moved = clip.channels.map { it.targetNodeName }.toSet()

    fun rest() = skeleton.getAllBones().forEach { it.localTransform.set(it.bindLocalTransform) }

    fun at(time: Float) {
        skeleton.getAllBones().forEach { bone ->
            if (bone.name in moved) bone.localTransform.identity() else bone.localTransform.set(bone.bindLocalTransform)
        }
        clip.update(time, skeleton)
    }

    fun place(bone: Int): Vector3f = IkSolvers.globalOf(parents, locals, bone).getTranslation(Vector3f())

    fun turn(bone: Int): Quaternionf =
        IkSolvers.globalOf(parents, locals, bone).getUnnormalizedRotation(Quaternionf()).normalize()
}

/** One hand of a clip, seen from the character as it faces +Z; [place] in metres. */
internal class ClipHand(val place: Vector3f, val turn: Quaternionf)

/** Where a clip's own hands are, before IK. */
class ClipHands private constructor(
    private val pose: ClipPose,
    private val hands: List<Int>,
    private val hips: Int?,
    private val scale: Float,
) {
    private val restHips: Float

    init {
        pose.rest()
        restHips = hips?.let { pose.place(it).x } ?: 0f
    }

    /** Halfway between both hands, in metres from the character's origin, seen as it faces +Z. */
    fun middle(time: Float, out: Vector3f = Vector3f()): Vector3f {
        pose.at(time)
        out.zero()
        hands.forEach { out.add(pose.place(it)) }
        return out.mul(scale / hands.size)
    }

    /** The left and the right hand, from over the hips to the side and as the clip has them otherwise. */
    internal fun both(time: Float): Pair<ClipHand, ClipHand> {
        pose.at(time)
        val aside = hips?.let { pose.place(it).x - restHips } ?: 0f
        val (left, right) = hands.map { ClipHand(pose.place(it).sub(aside, 0f, 0f).mul(scale), pose.turn(it)) }
        return left to right
    }

    companion object {
        /** Null when [skeleton] lacks a hand. */
        fun of(clip: Animation, skeleton: Skeleton, scale: Float = 1f): ClipHands? {
            val bones = TraversalGoals.limbBones(skeleton)
            val hands = listOfNotNull(bones[TraversalGoals.LEFT_HAND], bones[TraversalGoals.RIGHT_HAND])
            val hips = RootBone.resolve(skeleton)?.index
            return if (hands.size == 2) ClipHands(ClipPose(clip, skeleton), hands, hips, scale) else null
        }
    }
}

/** How high a clip's own feet are, before IK. */
class ClipFeet private constructor(
    private val pose: ClipPose,
    private val hips: Int,
    private val feet: List<Int>,
    private val scale: Float,
) {
    private val restHips: Float
    private val restFeet: List<Float>

    init {
        pose.rest()
        restHips = pose.place(hips).y
        restFeet = feet.map { pose.place(it).y }
    }

    /** Metres from the ground to the lower foot, with the hips held at their height at rest: above 0 in a crouch. */
    fun lift(time: Float): Float {
        pose.at(time)
        val hipsUp = pose.place(hips).y - restHips
        return scale * (feet.indices.minOf { pose.place(feet[it]).y - restFeet[it] } - hipsUp)
    }

    companion object {
        private val FEET =
            setOf(HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT, HumanoidBone.LEFT_TOES, HumanoidBone.RIGHT_TOES)

        /** Null when [skeleton] lacks the hips or every foot. */
        fun of(clip: Animation, skeleton: Skeleton, scale: Float = 1f): ClipFeet? {
            val hips = RootBone.resolve(skeleton) ?: return null
            val feet = skeleton.getAllBones().filter { HumanoidBone.fromName(it.name) in FEET }.map { it.index }
            return if (feet.isEmpty()) null else ClipFeet(ClipPose(clip, skeleton), hips.index, feet, scale)
        }
    }
}

/** Built-in paths carry the measurements of the shipped parkour clips. */
object MoveClips {

    /** The clips' own window names (`MixamoParkourClips`). */
    const val TOP = "top"
    const val LEDGE = "ledge"
    const val LAND = "land"

    /** A mark: the last foot leaves the wall. */
    const val OFF = "off"

    /** A mark: the first hand is on the next edge. */
    const val CATCH = "catch"

    /** A mark: both hands hold the edge he gets down from. */
    const val HOLD = "hold"

    /** A mark: he hangs under it. */
    const val DOWN = "down"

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
        val headings = ArrayList<Float>()
        val sides = ArrayList<Float>()
        val path = (0..points).map { i ->
            val t = clip.duration * i / points
            RootMotion.extract(track, root, settings, 0f, t, false, delta)
            val p = Vector3f(delta.translation).mul(scale)
            sides += p.x
            val before = headings.lastOrNull() ?: 0f
            headings += before + MotionMath.wrapAngle(delta.yaw - before)
            if (planar) WarpPoint(t, p.setComponent(0, 0f)) else WarpPoint(t, p, delta.yaw)
        }
        return MoveClip(clip.name, clip.duration, path, clip.warpWindows, loop, sides.last()).also {
            it.headings = headings
            it.sides = sides
            it.hipsStart = hipsStart(track, root).mul(scale)
            it.marks = clip.marks.associate { mark -> mark.name to mark.time }
        }
    }

    private fun hipsStart(track: RootTrack, root: RootBone): Vector3f {
        val hips = Matrix4f(root.parentModel).mul(track.local(root, 0f, Matrix4f())).getTranslation(Vector3f())
        return hips.sub(Matrix4f(root.parentModel).mul(root.bindLocal).getTranslation(Vector3f()))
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

    /** Off the wall at 4 m/s and 3.5 m/s up, turned half round to the right by 0.56 s; 0.8 s. */
    val JUMP_BACK: MoveClip get() {
        val end = 0.8f
        val path = (0..POINTS).map { i ->
            val t = end * i / POINTS
            val pushed = minOf(t, JUMP_BACK_OFF)
            val flown = t - pushed
            val share = pushed * pushed / (2f * JUMP_BACK_OFF)
            val up = 3.5f * (share + flown) - STANDARD_GRAVITY * flown * flown / 2f
            WarpPoint(t, v(0f, up, -4f * (share + flown)))
        }
        return MoveClip("jump_back", end, path, emptyList()).also { clip ->
            clip.marks = mapOf(OFF to JUMP_BACK_OFF)
            val half = -Math.PI.toFloat()
            clip.headings = path.map { half * MotionWarp.ease(it.time / JUMP_BACK_TURNED) }
        }
    }

    /** Seconds. */
    internal const val JUMP_BACK_OFF = 0.2f
    private const val JUMP_BACK_TURNED = 0.56f

    /** From a hang to a hang in 0.5 s. */
    internal fun hop(name: String, up: Float = 0f, side: Float = 0f): MoveClip {
        val end = 0.5f
        fun share(i: Int) = MotionWarp.progress(HOP_OFF / 2f, HOP_CATCH, end * i / POINTS)
        val path = (0..POINTS).map { WarpPoint(end * it / POINTS, v(0f, up * share(it), 0f)) }
        return MoveClip(name, end, path, emptyList()).also { clip -> clip.sides = (0..POINTS).map { side * share(it) } }
    }

    /** Seconds. */
    internal const val HOP_OFF = 0.18f
    internal const val HOP_CATCH = 0.4f

    /** From standing 0.35 m before an edge to a hang under it, turned half round to the right; 0.8 s. */
    internal val GET_DOWN: MoveClip get() = getDown("get_down", 2f)
    internal val GET_DOWN_LADDER: MoveClip get() = getDown("get_down_ladder", 1.84f)

    private fun getDown(name: String, drop: Float): MoveClip {
        val end = v(0f, -drop, 0.65f)
        val keys = listOf(0f to v(0f, 0f, 0f), 0.46f to v(0f, -0.3f, 0.1f), 0.95f to end, 1f to end)
        return keyed(name, 0.8f, keys).also { clip ->
            val half = -Math.PI.toFloat()
            clip.headings = clip.path.map { half * MotionWarp.ease(it.time / DOWN_HOLD) }
        }
    }

    /** Seconds. */
    internal const val DOWN_HOLD = 0.367f
    internal const val DOWN_END = 0.76f

    /** 1.15 m per 2 s cycle. */
    val WALL_UP: MoveClip get() = keyed("wall_up", 2f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, 1.15f, 0f)), loop = true)
    val WALL_DOWN: MoveClip get() = keyed("wall_down", 2f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, -1.15f, 0f)), loop = true)

    /** 0.5 m to the side per 0.833 s cycle. */
    internal val WALL_SIDE_RIGHT: MoveClip get() = wallSide("wall_side_right", -0.5f)
    internal val WALL_SIDE_LEFT: MoveClip get() = wallSide("wall_side_left", 0.5f)

    private fun wallSide(name: String, side: Float): MoveClip {
        val end = 0.833f
        val still = listOf(WarpPoint(0f, Vector3f()), WarpPoint(end, Vector3f()))
        return MoveClip(name, end, still, emptyList(), true, side)
    }

    /** 0.55 m per 0.6 s cycle. */
    val POLE: MoveClip get() = keyed("pole_climb", 0.6f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, 0.55f, 0f)), loop = true)

    /** 0.46 m per 0.77 s cycle. */
    val LADDER: MoveClip get() = keyed("ladder", 0.77f, listOf(0f to v(0f, 0f, 0f), 1f to v(0f, 0.46f, 0f)), loop = true)
}
