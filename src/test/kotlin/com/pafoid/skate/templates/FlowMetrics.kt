package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.acos

object FlowMetrics {
    private const val RUN_SPEED = 8f
    private const val FPS = 60f
    private const val SETTLED = 40

    private fun step(from: FlowFrame, to: FlowFrame, bone: HumanoidBone): Vector3f {
        val before = Vector3f(from.bones.getValue(bone)).sub(from.feet)
        return Vector3f(to.bones.getValue(bone)).sub(to.feet).sub(before)
    }

    fun pop(frames: List<FlowFrame>): Float = frames.drop(SETTLED).windowed(3).maxOf { (a, b, c) ->
        c.bones.keys.maxOf { step(b, c, it).distance(step(a, b, it)) }
    } * 100f

    fun headTurn(frames: List<FlowFrame>): Float = frames.drop(SETTLED).zipWithNext().maxOf { (a, b) ->
        val dot = abs(a.turns.getValue(HumanoidBone.HEAD).dot(b.turns.getValue(HumanoidBone.HEAD)))
        Math.toDegrees(2.0 * acos(dot.coerceAtMost(1f))).toFloat()
    }

    fun cameraJump(frames: List<FlowFrame>): Float = frames.drop(SETTLED).zipWithNext().maxOf { (a, b) ->
        b.eye.distance(a.eye) - b.feet.distance(a.feet)
    }

    fun cameraStep(frames: List<FlowFrame>): Float =
        frames.drop(SETTLED).zipWithNext().maxOf { (a, b) -> b.eye.distance(a.eye) }

    fun cameraToHead(frames: List<FlowFrame>): Float =
        frames.drop(SETTLED).minOf { it.eye.distance(it.bones.getValue(HumanoidBone.HEAD)) }

    fun secondsLost(frames: List<FlowFrame>, from: Float, to: Float): Float {
        val start = frames.first { it.feet.z < from }
        val end = checkNotNull(frames.firstOrNull { it.feet.z < to }) { "never reaches z $to" }
        return (end.index - start.index) / FPS - (start.feet.z - end.feet.z) / RUN_SPEED
    }
}
