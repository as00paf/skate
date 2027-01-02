package com.pafoid.skate.engine.animation

import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Times as long as asked that a [PoseFade] may take. */
internal const val LONGEST = 1.8f

/** How much of an old pose is left at [t], 0..1 of a fade: 1 to 0, starting and ending without speed. */
internal fun fadeOut(t: Float): Float = 1f - t * t * (3f - 2f * t)

/** How far an old movement goes on: from speed 1 back to 0, ending without a change of speed, which is a jerk. */
internal fun slowDown(t: Float): Float = t * (1f - t) * (1f - t) * (1f - t)

/**
 * Fades one character's single clip in from the pose on screen, even in the middle of another fade. Only the new clip
 * plays: how far each bone stands off it, and how fast it moves against it, fades to nothing. A pose with a limb
 * that swings fast, as a runner's legs do, gets up to [LONGEST] times as long.
 *
 * It sees the pose before IK, which would otherwise be applied twice. Nothing is allocated after construction.
 */
class PoseFade(val boneCount: Int) {
    /** At most two; they do not bend backward in the next fade. */
    internal var knees: List<Knee> = emptyList()

    private var shown = Array(boneCount) { Matrix4f() }
    private var before = Array(boneCount) { Matrix4f() }

    /** How many of [shown] and [before] hold a pose that one movement connects. */
    private var known = 0

    /** Seconds from [before] to [shown]. */
    private var step = 0f

    private var clip: Any? = null
    private var starting = false
    private var phase = Phase.NONE

    /** Seconds since the fade started. */
    private var time = 0f

    /** Seconds of the fade. */
    private var length = 0f

    /** Nine values per bone: move, turn (axis times radians, in the parent's frame) and scale. */
    private val off = FloatArray(boneCount * STRIDE)
    private val speed = FloatArray(boneCount * STRIDE)

    /** By knee: the bend the fade started with. */
    private val bends = FloatArray(2)
    private val goals = FloatArray(2)

    private class Trs {
        val move = Vector3f()
        val turn = Quaternionf()
        val scale = Vector3f()

        fun read(m: Matrix4f) = also {
            m.getTranslation(move)
            m.getNormalizedRotation(turn)
            m.getScale(scale)
        }
    }

    private enum class Phase { NONE, FIRST, FADING }

    private val now = Trs()
    private val last = Trs()
    private val goal = Trs()
    private val spin = Quaternionf()
    private val vector = Vector3f()
    private val near = Vector3f()

    /** The pose on screen and the one [seconds] before it; they are written again by the next [show]. */
    class Movement(val shown: Array<Matrix4f>, val before: Array<Matrix4f>, val seconds: Float)

    /** Null while there are no two poses of one movement. */
    val movement: Movement? get() = if (known > 1 && step > 0f) Movement(shown, before, step) else null

    /** The next [show] starts a fade. */
    fun start() {
        starting = true
    }

    /** The next fade starts from the pose on screen at rest: the clip was paused. */
    fun hold() {
        known = minOf(known, 1)
    }

    /** Something else posed the character: there is nothing to fade from. */
    fun forget() {
        known = 0
        phase = Phase.NONE
    }

    /**
     * The body turned by [yaw] radians about +Y from one frame to the next: what was shown, and what is left of it,
     * stays where it is on screen. [root] carries the whole pose.
     */
    fun bodyTurned(root: RootBone, yaw: Float) {
        val bone = root.index
        if (bone !in 0 until boneCount) return
        val back = root.turnedBy(-yaw)
        shown[bone].mulLocal(back)
        before[bone].mulLocal(back)
        val turn = back.getNormalizedRotation(Quaternionf())
        for (kept in listOf(off, speed)) {
            for (at in listOf(bone * STRIDE, bone * STRIDE + TURN)) {
                vector.set(kept[at], kept[at + 1], kept[at + 2]).rotate(turn)
                kept[at] = vector.x
                kept[at + 1] = vector.y
                kept[at + 2] = vector.z
            }
        }
    }

    /** [pose] holds [clip]'s bones and gets those to show; [dt] and [left] (of the fade) are seconds. */
    fun show(pose: Array<Matrix4f>, clip: Any, dt: Float, left: Float) {
        val cut = starting || clip !== this.clip
        when {
            left <= 0f && cut -> forget()
            starting && known > 0 -> begin(pose, dt, left)
            cut -> forget()
            phase != Phase.NONE -> {
                time += dt
                if (phase == Phase.FIRST && dt > 0f) {
                    measureSpeed(pose, dt)
                    phase = Phase.FADING
                }
                if (time >= length) phase = Phase.NONE
            }
        }
        starting = false
        this.clip = clip
        if (phase != Phase.NONE) addOffset(pose, dt)
        remember(pose, dt)
    }

    /** The first frame carries the shown movement on; how fast the new clip moves is known only from its second. */
    private fun begin(pose: Array<Matrix4f>, dt: Float, left: Float) {
        time = 0f
        length = left
        phase = Phase.FIRST
        speed.fill(0f)
        knees.forEachIndexed { i, knee -> bends[i] = knee.bend(shown) }
        for (bone in 0 until boneCount) {
            readOffset(bone, pose[bone], dt)
            turnOf(spin, near.zero(), vector)
            val o = bone * STRIDE
            off[o] = now.move.x - goal.move.x
            off[o + 1] = now.move.y - goal.move.y
            off[o + 2] = now.move.z - goal.move.z
            off[o + TURN] = vector.x
            off[o + TURN + 1] = vector.y
            off[o + TURN + 2] = vector.z
            off[o + SCALE] = now.scale.x - goal.scale.x
            off[o + SCALE + 1] = now.scale.y - goal.scale.y
            off[o + SCALE + 2] = now.scale.z - goal.scale.z
        }
    }

    private fun measureSpeed(pose: Array<Matrix4f>, dt: Float) {
        var longest = 1f
        for (bone in 0 until boneCount) {
            readOffset(bone, pose[bone], dt)
            val o = bone * STRIDE
            speed[o] = (now.move.x - goal.move.x - off[o]) / dt
            speed[o + 1] = (now.move.y - goal.move.y - off[o + 1]) / dt
            speed[o + 2] = (now.move.z - goal.move.z - off[o + 2]) / dt
            near.set(off[o + TURN], off[o + TURN + 1], off[o + TURN + 2])
            turnOf(spin, near, vector).sub(near).div(dt)
            limit(vector, MAX_TURN_SPEED)
            speed[o + TURN] = vector.x
            speed[o + TURN + 1] = vector.y
            speed[o + TURN + 2] = vector.z
            longest = maxOf(longest, longer(near.length(), vector.length(), length))
        }
        length *= longest
    }

    /** Into [now] the shown bone moved on by [dt], into [goal] the clip's, into [spin] the turn between them. */
    private fun readOffset(bone: Int, target: Matrix4f, dt: Float) {
        now.read(shown[bone])
        if (known > 1 && step > 0f) {
            last.read(before[bone])
            val ahead = minOf(dt, MAX_AHEAD_SECONDS) / step
            now.turn.mul(last.turn.conjugate(), spin)
            limit(turnOf(spin, near.zero(), vector).div(step), MAX_TURN_SPEED).mul(ahead * step)
            now.turn.premul(rotationOf(vector, spin))
            last.move.sub(now.move).mul(-ahead)
            now.move.add(last.move)
        }
        goal.read(target)
        now.turn.mul(last.turn.set(goal.turn).conjugate(), spin)
    }

    private fun addOffset(pose: Array<Matrix4f>, dt: Float) {
        val stay = fadeOut((time / length).coerceIn(0f, 1f))
        val go = length * slowDown((time / length).coerceIn(0f, 1f))
        fun at(i: Int) = off[i] * stay + speed[i] * go
        for (i in knees.indices) goals[i] = knees[i].bend(pose)
        for (bone in 0 until boneCount) {
            val o = bone * STRIDE
            goal.read(pose[bone])
            vector.set(at(o + TURN), at(o + TURN + 1), at(o + TURN + 2))
            goal.turn.premul(rotationOf(vector, spin))
            goal.move.add(at(o), at(o + 1), at(o + 2))
            goal.scale.add(off[o + SCALE] * stay, off[o + SCALE + 1] * stay, off[o + SCALE + 2] * stay)
            pose[bone].translationRotateScale(goal.move, goal.turn, goal.scale)
        }
        if (dt <= 0f) return
        for ((i, knee) in knees.withIndex()) knee.keep(pose, stay, bends[i], goals[i], knee.bend(shown), dt)
    }

    private fun remember(pose: Array<Matrix4f>, dt: Float) {
        if (dt > 0f || known == 0) {
            val oldest = before
            before = shown
            shown = oldest
            step = dt
            known = minOf(known + 1, 2)
        }
        for (bone in 0 until boneCount) shown[bone].set(pose[bone])
    }

    private companion object {
        const val STRIDE = 9
        const val TURN = 3
        const val SCALE = 6

        /** For characters updated less than every frame. */
        const val MAX_AHEAD_SECONDS = 0.05f

        /** Radians per second. */
        const val MAX_TURN_SPEED = 30f

        /** Radians per second squared a bone may turn with before its fade gets longer. */
        const val GENTLE = 160f

        const val TWO_PI = (2.0 * Math.PI).toFloat()
        const val TINY = 1e-6f

        /** How much longer than [length] to fade [turn] radians at [speed] so that the bone stays [GENTLE]. */
        fun longer(turn: Float, speed: Float, length: Float): Float {
            val gentle = (2f * speed + sqrt(4f * speed * speed + 6f * GENTLE * turn)) / GENTLE
            return (gentle / length).coerceIn(1f, LONGEST)
        }

        fun limit(v: Vector3f, most: Float): Vector3f = if (v.length() > most) v.normalize(most) else v

        /** Axis times angle of [q]; of the two ways round, the one closer to [near]. */
        fun turnOf(q: Quaternionf, near: Vector3f, out: Vector3f): Vector3f {
            val sign = if (q.w < 0f) -1f else 1f
            val length = sqrt(q.x * q.x + q.y * q.y + q.z * q.z)
            if (length < TINY) return out.zero()
            val angle = 2f * atan2(length, q.w * sign)
            out.set(q.x, q.y, q.z).mul(sign / length)
            val along = out.dot(near)
            return out.mul(if (along < angle - TWO_PI / 2f) angle - TWO_PI else angle)
        }

        fun rotationOf(turn: Vector3f, out: Quaternionf): Quaternionf {
            val angle = turn.length()
            if (angle < TINY) return out.identity()
            val s = sin(angle / 2f) / angle
            return out.set(turn.x * s, turn.y * s, turn.z * s, cos(angle / 2f))
        }
    }
}
