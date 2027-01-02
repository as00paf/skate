package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.PostureMath
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

object FlowMetrics {
    private const val RUN_SPEED = 8f
    private const val FPS = 60f
    private const val FEET_ARRIVE = 12
    private const val SETTLED = 40
    private const val JOLT_FRAMES = 5
    private const val STEADY = 6
    private const val HEAD_RADIUS = 0.2f
    private const val FOOT_LENGTH = 0.2f
    private val FEET = listOf(
        HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT, HumanoidBone.LEFT_TOES, HumanoidBone.RIGHT_TOES,
    )

    private fun step(from: FlowFrame, to: FlowFrame, bone: HumanoidBone): Vector3f {
        val before = Vector3f(from.bones.getValue(bone)).sub(from.feet)
        return Vector3f(to.bones.getValue(bone)).sub(to.feet).sub(before)
    }

    fun pop(frames: List<FlowFrame>): Float = frames.drop(SETTLED).windowed(3).maxOf { (a, b, c) ->
        c.bones.keys.maxOf { step(b, c, it).distance(step(a, b, it)) }
    } * 100f

    fun fadePop(frames: List<FlowFrame>): Float = clipPop(frames) { _, _, c -> c.fade > 0f }

    fun fadeEndPop(frames: List<FlowFrame>): Float = clipPop(frames) { a, _, c -> a.fade > 0f && c.fade <= 0f }

    private fun clipPop(frames: List<FlowFrame>, counts: (FlowFrame, FlowFrame, FlowFrame) -> Boolean): Float =
        frames.drop(SETTLED).windowed(3).filter { (a, b, c) -> counts(a, b, c) }.maxOf { (a, b, c) ->
            c.clipBones.keys.maxOf { bone ->
                fun at(f: FlowFrame) = Vector3f(f.clipBones.getValue(bone)).sub(f.feet)
                at(c).sub(at(b)).distance(at(b).sub(at(a)))
            }
        } * 100f

    fun fadeTurn(frames: List<FlowFrame>): Float =
        frames.drop(SETTLED).windowed(3).filter { (_, _, c) -> c.fade > 0f }.maxOf { (a, b, c) ->
            c.clipTurns.keys.maxOf { turned(b, c, it).distance(turned(a, b, it)) }
        }

    private fun turned(from: FlowFrame, to: FlowFrame, bone: HumanoidBone): Vector3f {
        val turn = Quaternionf(to.clipTurns.getValue(bone)).mul(Quaternionf(from.clipTurns.getValue(bone)).conjugate())
        if (turn.w < 0f) turn.mul(-1f)
        val axis = Vector3f(turn.x, turn.y, turn.z)
        val sine = axis.length()
        return if (sine < 1e-6f) axis.zero() else axis.mul(Math.toDegrees(2.0 * atan2(sine, turn.w)).toFloat() / sine)
    }

    private fun turn(from: FlowFrame, to: FlowFrame, bone: HumanoidBone): Float {
        val dot = abs(from.turns.getValue(bone).dot(to.turns.getValue(bone)))
        return Math.toDegrees(2.0 * acos(dot.coerceAtMost(1f))).toFloat()
    }

    fun armTurn(frames: List<FlowFrame>, bones: List<HumanoidBone>): Float =
        frames.drop(SETTLED).zipWithNext().maxOf { (a, b) -> bones.maxOf { turn(a, b, it) } }

    fun footHeight(frame: FlowFrame): Float = FEET.minOf { frame.bones.getValue(it).y - frame.feet.y } * 100f

    fun feetTravelCm(frames: List<FlowFrame>, shown: String): Float {
        val start = frames.indexOfFirst { it.shown == shown }
        fun at(i: Int, foot: HumanoidBone) = Vector3f(frames[i].clipBones.getValue(foot)).sub(frames[i].feet)
        val feet = listOf(HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT)
        return feet.maxOf { at(start + FEET_ARRIVE, it).distance(at(start - 1, it)) } * 100f
    }

    fun hipsOffBody(frames: List<FlowFrame>): Float = frames.maxOf {
        val hips = it.bones.getValue(HumanoidBone.HIPS)
        hypot(hips.x - it.feet.x, hips.z - it.feet.z)
    } * 100f

    fun headTurn(frames: List<FlowFrame>): Float =
        frames.drop(SETTLED).zipWithNext().maxOf { (a, b) -> turn(a, b, HumanoidBone.HEAD) }

    fun cameraJump(frames: List<FlowFrame>): Float = frames.drop(SETTLED).zipWithNext().maxOf { (a, b) ->
        b.eye.distance(a.eye) - b.feet.distance(a.feet)
    }

    fun cameraStep(frames: List<FlowFrame>): Float =
        frames.drop(SETTLED).zipWithNext().maxOf { (a, b) -> b.eye.distance(a.eye) }

    fun cameraToHead(frames: List<FlowFrame>): Float =
        frames.drop(SETTLED).minOf { it.eye.distance(it.bones.getValue(HumanoidBone.HEAD)) }

    private fun offCentre(f: FlowFrame, point: Vector3f, margin: Float): Float {
        val pitch = Math.toRadians(f.view.x.toDouble()).toFloat()
        val yaw = Math.toRadians(f.view.y.toDouble()).toFloat()
        val ahead = Vector3f(sin(yaw) * cos(pitch), -sin(pitch), -cos(yaw) * cos(pitch))
        val up = Vector3f(sin(yaw) * sin(pitch), cos(pitch), -cos(yaw) * sin(pitch))
        val arm = Vector3f(point).sub(f.eye)
        val depth = arm.dot(ahead)
        if (depth <= margin) return Float.POSITIVE_INFINITY
        return (abs(arm.dot(up)) + margin) / (depth * tan(Math.toRadians(f.fov / 2.0)).toFloat())
    }

    fun jolt(frames: List<FlowFrame>): Float = frames.drop(SETTLED).windowed(JOLT_FRAMES)
        .filter { few -> few.any { it.move != TraversalState.NONE } }
        .maxOf { (a, b, c) ->
            Vector3f(c.feet).sub(b.feet).distance(Vector3f(b.feet).sub(a.feet))
        } * 100f

    fun forwardSpeeds(frames: List<FlowFrame>, move: TraversalState): List<Float> =
        frames.zipWithNext().filter { (a, b) -> a.move == move && b.move == move }
            .map { (a, b) -> (a.feet.z - b.feet.z) * FPS }

    fun wrongPoses(frames: List<FlowFrame>): List<String> {
        val falling = frames.filter { it.shown == LocomotionState.AIR.name && it.grounded }
            .map { "falls on the ground in frame ${it.index}" }
        val spells = frames.indices.filter { it == 0 || frames[it].shown != frames[it - 1].shown }
        val flickers = spells.zipWithNext().filter { (from, to) ->
            frames[from].shown == PostureMath.BALANCE && to - from < STEADY
        }
        return falling + flickers.map { (from, _) -> "balances for a moment in frame ${frames[from].index}" }
    }

    fun offPicture(f: FlowFrame): Float = maxOf(
        offCentre(f, f.bones.getValue(HumanoidBone.HEAD), HEAD_RADIUS),
        offCentre(f, f.bones.getValue(HumanoidBone.LEFT_FOOT), FOOT_LENGTH),
        offCentre(f, f.bones.getValue(HumanoidBone.RIGHT_FOOT), FOOT_LENGTH),
    )

    fun secondsLost(frames: List<FlowFrame>, from: Float, to: Float): Float {
        val start = frames.first { it.feet.z < from }
        val end = checkNotNull(frames.firstOrNull { it.feet.z < to }) { "never reaches z $to" }
        return (end.index - start.index) / FPS - (start.feet.z - end.feet.z) / RUN_SPEED
    }
}
