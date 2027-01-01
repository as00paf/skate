package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.Motion
import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.animation.timeOf
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.gameplay.ik.FootIkLeg
import com.pafoid.skate.engine.gameplay.ik.StrideFrame
import com.pafoid.skate.engine.gameplay.ik.StrideTimes
import com.pafoid.skate.engine.gameplay.skate.player.SkateMark
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.WeakHashMap

/** Finds the foot a push clip puts on the ground, from the clip's marks, and keeps it there ([FootIkLeg.stride]). */
internal class PushStrides {
    /** The foot on the ground in the clip as made, and how far its ball goes from the plant to the toe-off. */
    private class Push(val times: StrideTimes, val leftFoot: Boolean, val travel: Vector3f)

    private class Found(val push: Push?)

    private val pushes = WeakHashMap<Motion, Found>()

    /** Null [feet]: no clip places them on a board. */
    fun update(rider: GameObject, feet: ClipFeet?, legs: List<FootIkLeg>, frame: StrideFrame) {
        val machine = rider.getComponent<Animator>()?.stateMachine
        if (feet == null || machine == null) {
            legs.forEach { it.stride.rest(frame.dt) }
            return
        }
        val velocity = rider.getComponent<RigidBody3D>()?.linearVelocity ?: Vector3f()
        val motion = machine.motionOf(machine.leadState)
        val push = pushes.getOrPut(motion) { Found(find(machine, motion, feet.skeleton)) }.push
        for (leg in legs) {
            val ball = push?.takeIf { leg.isLeft() == (it.leftFoot != machine.mirrored) }?.let { feet.ball(leg) }
            if (ball == null) {
                leg.stride.rest(frame.dt)
                continue
            }
            val seconds = motion.duration(machine.parameters)
            val half = half(push, machine, velocity, frame.world)
            leg.stride.step(machine.leadTime * seconds, push.times, ball, half, frame)
        }
    }

    private fun half(push: Push, machine: AnimationStateMachine, velocity: Vector3f, world: Matrix4f): Vector3f {
        val down = (push.times.toeOff - push.times.plant) / machine.leadRate.coerceAtLeast(MIN_RATE)
        val ground = Matrix4f(world).invert().transformDirection(Vector3f(velocity)).mul(down)
        val travel = Vector3f(push.travel).also {
            if (machine.mirrored) it.x = -it.x
            if (machine.turned) it.mul(-1f, 1f, -1f)
        }
        return ground.add(travel).mul(0.5f, 0f, 0.5f)
    }

    private fun find(machine: AnimationStateMachine, motion: Motion, skeleton: Skeleton): Push? {
        val times = timesOf(motion, motion.duration(machine.parameters)) ?: return null
        return balls(machine, motion, times.plant, skeleton).minByOrNull { it.value.y }?.let { (leftFoot, atPlant) ->
            val atToeOff = balls(machine, motion, times.toeOff, skeleton).getValue(leftFoot)
            Push(times, leftFoot, atToeOff.sub(atPlant))
        }
    }

    private fun timesOf(motion: Motion, duration: Float): StrideTimes? {
        fun at(mark: String) = motion.marks.timeOf(mark)
        val plant = at(SkateMark.PLANT)
        val toeOff = at(SkateMark.TOE_OFF)
        if (plant == null || toeOff == null || toeOff <= plant) return null
        return StrideTimes(at(SkateMark.STEP_OFF) ?: 0f, plant, toeOff, at(SkateMark.STEP_ON) ?: duration)
    }

    private fun balls(
        machine: AnimationStateMachine, motion: Motion, time: Float, skeleton: Skeleton,
    ): Map<Boolean, Vector3f> {
        val pose = Pose(skeleton.boneCount)
        motion.evaluate(machine.parameters, time / motion.duration(machine.parameters), pose)
        val locals = Array(skeleton.boneCount) { pose.toMatrix(it, Matrix4f()) }
        val parents = IkPass.parentsOf(skeleton)
        return listOf(true, false).mapNotNull { left ->
            ballOf(skeleton, left)?.let { left to IkSolvers.globalOf(parents, locals, it).getTranslation(Vector3f()) }
        }.toMap()
    }

    private companion object {
        const val MIN_RATE = 0.1f
    }
}

internal fun FootIkLeg.isLeft(): Boolean? =
    resolved?.let { HumanoidBone.fromName(it.endBone) }?.name?.startsWith("LEFT")

/** The bone the foot rolls over. */
internal fun ballOf(skeleton: Skeleton, left: Boolean): Int? {
    val ball = if (left) HumanoidBone.LEFT_TOES else HumanoidBone.RIGHT_TOES
    return skeleton.getAllBones().firstOrNull { HumanoidBone.fromName(it.name) == ball }?.index
}
