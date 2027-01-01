package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.gameplay.ik.FootIkLeg
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.sqrt

/**
 * Where the feet of a clip that places them on its own mount go when that mount leans with the ground: the clip was
 * made on the flat, so its feet lean the same way. All in model space.
 */
internal class ClipFeet(private val lean: Matrix4f, animator: Animator, skeletonComponent: SkeletonComponent) {
    val skeleton = skeletonComponent.pose.skeleton
    private val parents = IkPass.parentsOf(skeleton)
    private val locals = skeletonComponent.pose.localTransforms.let { shown ->
        animator.ik.sourcePose?.takeIf { it.size == shown.size } ?: shown
    }

    private val rest by lazy {
        Array(skeleton.boneCount) { skeleton.bones[it]?.bindLocalTransform ?: Matrix4f() }
    }

    /** The mount's up. */
    val up: Vector3f = lean.transformDirection(Vector3f(0f, 1f, 0f)).normalize()

    /** Where the ball of the foot is; null when the rig has none. */
    fun ball(leg: FootIkLeg): Vector3f? {
        val bone = leg.isLeft()?.let { ballOf(skeleton, it) } ?: return null
        return Matrix4f(lean).mul(IkSolvers.globalOf(parents, locals, bone)).getTranslation(Vector3f())
    }

    /** The hips are [hipDrop] metres too high to reach [ankle]; a foot that has pushed does not pull them down. */
    class Goal(val ankle: Vector3f, val turn: Quaternionf, val hipDrop: Float, val toBall: Vector3f?)

    /** Null when the rig has no such leg. */
    fun goal(leg: FootIkLeg): Goal? {
        val chain = leg.resolved?.let { listOf(it.rootBone, it.midBone, it.endBone) }.orEmpty()
            .mapNotNull { name -> skeleton.getBoneByName(name)?.let { IkSolvers.globalOf(parents, locals, it.index) } }
        if (chain.size < BONES) return null
        val (hip, knee, foot) = chain
        val from = hip.getTranslation(Vector3f())
        val bend = knee.getTranslation(Vector3f())
        val ankle = foot.getTranslation(Vector3f())
        val length = from.distance(bend) + bend.distance(ankle)
        val reach = maxOf(length * (1f - FootIkBinder.LEG_SOFTNESS), from.distance(ankle))
        val leaned = Matrix4f(lean).mul(foot)
        val clip = leaned.getTranslation(Vector3f())
        val goal = Vector3f(clip).add(leg.stride.offset)
        val drop = hipDrop(from, if (leg.stride.leaving) clip else goal, reach)
        val turn = leaned.getUnnormalizedRotation(Quaternionf()).normalize()
        return Goal(goal, turn, drop, ball(leg)?.sub(clip))
    }

    /**
     * Lifts [ankle] when its foot, on the way to or from its place on the deck, [spot], goes through that deck:
     * between two flat feet a blended pose tips one. A clip that has the whole pose, [share] 1, keeps its feet.
     */
    fun liftOut(leg: FootIkLeg, goal: Goal, ankle: Vector3f, spot: Vector3f, share: Float) {
        if (share < 1f) ankle.fma(dip(leg, goal, ankle, spot), up)
    }

    private fun dip(leg: FootIkLeg, goal: Goal, ankle: Vector3f, spot: Vector3f): Float {
        val aside = Vector3f(ankle).sub(spot)
        val heel = aside.dot(up)
        if (aside.fma(-heel, up).length() > NEAR_SPOT) return 0f
        val toes = goal.toBall?.let { heel + leg.ankleHeight + it.dot(up) - restBallHeight(leg) } ?: heel
        return (-minOf(heel, toes)).takeIf { it in 0f..MAX_DIP } ?: 0f
    }

    private fun restBallHeight(leg: FootIkLeg): Float {
        val ball = leg.isLeft()?.let { ballOf(skeleton, it) } ?: return 0f
        return IkSolvers.globalOf(parents, rest, ball).m31()
    }

    private fun hipDrop(hip: Vector3f, ankle: Vector3f, reach: Float): Float {
        val aside = (hip.x - ankle.x) * (hip.x - ankle.x) + (hip.z - ankle.z) * (hip.z - ankle.z)
        val height = sqrt((reach * reach - aside).coerceAtLeast(0f))
        return (hip.y - ankle.y - height).coerceAtLeast(0f)
    }

    private companion object {
        const val BONES = 3

        /** Metres. A foot farther from its place, or deeper, pushes on the ground. */
        const val NEAR_SPOT = 0.2f
        const val MAX_DIP = 0.06f
    }
}
