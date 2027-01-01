package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.PoseFade
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.ceil

/**
 * Finds where to start a walk or run [clip] so that the legs carry on from the step they are in: it plays the fade
 * from every part of the clip and takes the one in which the legs are jerked least.
 */
internal class StepIn private constructor(
    private val clip: Animation,
    /** The hips, then the legs, each after its parent. */
    private val bones: List<Int>,
    /** By place in [bones]; -1 for the hips. */
    private val above: List<Int>,
    /** What carries the hips, in model space. */
    private val base: Matrix4f,
    skeleton: Skeleton,
) {
    private val fade = PoseFade(bones.size)
    private val pose = Array(bones.size) { Matrix4f() }
    private val globals = Array(bones.size) { Matrix4f() }

    /** Where the joints were in the last three poses, the newest last. */
    private var places = List(3) { Array(bones.size) { Vector3f() } }

    /** By phase. */
    private val poses: List<Array<Matrix4f>>

    /** How low each joint gets in the clip: lower is in the ground. */
    private val lowest: FloatArray

    init {
        val all = skeleton.getAllBones()
        val kept = all.map { Matrix4f(it.localTransform) }
        poses = List(PHASES) { phase ->
            clip.update(clip.duration * phase / PHASES, skeleton)
            Array(bones.size) { Matrix4f(skeleton.bones[bones[it]]?.localTransform ?: Matrix4f()) }
        }
        all.forEachIndexed { i, bone -> bone.localTransform.set(kept[i]) }
        val heights = poses.map { own ->
            for (i in bones.indices) pose[i].set(own[i])
            place()
            FloatArray(bones.size) { places[2][it].y }
        }
        lowest = FloatArray(bones.size) { i -> heights.minOf { it[i] } }
    }

    /** Seconds into the clip, which plays at [rate] after [shown]; the fade is asked to take [blend] seconds. */
    fun timeFor(shown: PoseFade.Movement, rate: Float, blend: Float): Float {
        see(shown)
        val stands = bones.indices.all { places[2][it].distance(places[1][it]) < STILL * shown.seconds }
        if (stands) return 0f
        return clip.duration * (0 until PHASES).minBy { jerk(it, shown, rate, blend) } / PHASES
    }

    private fun see(shown: PoseFade.Movement) {
        fade.forget()
        for (past in listOf(shown.before, shown.shown)) {
            for (i in bones.indices) pose[i].set(past[bones[i]])
            fade.show(pose, past, shown.seconds, 0f)
            place()
        }
    }

    private fun jerk(phase: Int, shown: PoseFade.Movement, rate: Float, blend: Float): Float {
        see(shown)
        for (i in bones.indices) {
            val step = places[2][i].sub(places[1][i], Vector3f()).mul(FRAME / shown.seconds)
            places[2][i].sub(step, places[1][i])
        }
        fade.start()
        var sum = 0f
        for (frame in 1..ceil(blend * AHEAD / FRAME).toInt() + 1) {
            val at = phase + frame * FRAME * rate / clip.duration * PHASES
            val from = poses[Math.floorMod(at.toInt(), PHASES)]
            val to = poses[Math.floorMod(at.toInt() + 1, PHASES)]
            for (i in bones.indices) from[i].lerp(to[i], at - at.toInt(), pose[i])
            fade.show(pose, clip, FRAME, maxOf(blend - frame * FRAME, TINY))
            place()
            sum += jerkNow()
        }
        return sum
    }

    private fun place() {
        places = listOf(places[1], places[2], places[0])
        for (i in bones.indices) {
            val parent = above[i]
            if (parent < 0) base.mul(pose[i], globals[i]) else globals[parent].mul(pose[i], globals[i])
            globals[i].getTranslation(places[2][i])
        }
    }

    private fun jerkNow(): Float {
        var sum = 0f
        val (first, second, third) = places
        for (i in bones.indices) {
            val a = first[i]
            val b = second[i]
            val c = third[i]
            val x = c.x - 2f * b.x + a.x
            val y = c.y - 2f * b.y + a.y
            val z = c.z - 2f * b.z + a.z
            val square = x * x + y * y + z * z
            val under = (lowest[i] - c.y).coerceAtLeast(0f) * IN_THE_GROUND
            sum += square * square + under * under * under * under
        }
        return sum
    }

    companion object {
        private const val PHASES = 64
        private const val FRAME = 1f / 60f

        /** Metres per second. */
        private const val STILL = 0.2f
        private const val TINY = 1e-4f

        /** Blends looked at: one just past the end, where the clip is on its own again. */
        private const val AHEAD = 1.1f

        /** How much a metre in the ground counts against a metre of jerk. */
        private const val IN_THE_GROUND = 0.1f

        /** Null for a rig without two legs. */
        fun of(clip: Animation, skeleton: Skeleton): StepIn? {
            val wanted = LegIk.humanoid()
            val legs = wanted.mapNotNull { FootIkLegs.resolve(it, skeleton) }
            val parents = IkPass.parentsOf(skeleton)
            val hips = legs.firstOrNull()?.let { skeleton.getBoneByName(it.rootBone) }?.let { parents[it.index] } ?: -1
            if (legs.size < wanted.size || clip.duration <= 0f || hips < 0) return null
            val bones = listOf(hips) + legs.flatMap { leg -> chain(skeleton, parents, leg, hips) }
            val above = bones.map { if (it == hips) -1 else bones.indexOf(parents[it]) }
            val binds = Array(skeleton.boneCount) { Matrix4f(skeleton.bones[it]?.bindLocalTransform ?: Matrix4f()) }
            return StepIn(clip, bones, above, IkSolvers.globalOf(parents, binds, parents[hips]), skeleton)
        }

        /** From the thigh to the toes. */
        private fun chain(skeleton: Skeleton, parents: IntArray, leg: LegIk, hips: Int): List<Int> {
            val foot = skeleton.getBoneByName(leg.endBone)?.index ?: return emptyList()
            val end = parents.indexOf(foot).takeIf { it >= 0 } ?: foot
            return generateSequence(end) { parents[it] }.takeWhile { it >= 0 && it != hips }.toList().reversed()
        }
    }
}
