package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The knee between [thigh] and [shin]. Two poses that bend it forward can have one between them that bends it
 * backward: [keepForward] takes that out of a fade. [side] is what it bends around, in the frame of the thigh.
 */
internal class Knee private constructor(
    private val thigh: Int,
    private val shin: Int,
    private val foot: Int,
    private val side: Vector3f,
) {
    private val along = Vector3f()
    private val below = Vector3f()
    private val turn = Quaternionf()
    private val ankle = Matrix4f()
    private val leg = Matrix4f()

    /** Radians from a straight leg; the heel goes back. */
    fun bend(pose: Array<Matrix4f>): Float {
        pose[shin].getTranslation(along).normalize()
        pose[shin].transformDirection(pose[foot].getTranslation(below)).normalize()
        val straight = along.dot(below)
        val angle = atan2(along.cross(below).dot(side), straight)
        return if (angle < FARTHEST_BACK) angle + FULL_TURN else angle
    }

    /** A knee that bends backward in [pose] bends forward as far instead; its foot stays where it is. */
    fun keepForward(pose: Array<Matrix4f>) {
        val back = -bend(pose)
        if (back <= 0f) return
        ankle.set(pose[thigh]).mul(pose[shin]).mul(pose[foot])
        val above = pose[shin].getTranslation(along).length()
        val under = pose[foot].getTranslation(below).length()
        val atHip = atan2(under * sin(back), above + under * cos(back))
        pose[thigh].rotate(-2f * atHip, side)
        val straightened = turn.rotationAxis(2f * back, side)
        pose[shin].setTranslation(0f, 0f, 0f).rotateLocal(straightened).setTranslation(along)
        pose[foot].set(leg.set(pose[thigh]).mul(pose[shin]).invert().mul(ankle)).setTranslation(below)
    }

    companion object {
        private const val FULL_TURN = (2.0 * Math.PI).toFloat()

        /** A heel folded up past the thigh is not a knee bent backward. */
        private const val FARTHEST_BACK = -FULL_TURN / 4f

        /** Empty for a rig without two legs with feet. */
        fun of(skeleton: Skeleton): List<Knee> {
            val bones = skeleton.getAllBones()
            val parents = IkPass.parentsOf(skeleton)
            val binds = Array(skeleton.boneCount) { Matrix4f(skeleton.bones[it]?.bindLocalTransform ?: Matrix4f()) }
            fun at(bone: Int) = IkSolvers.globalOf(parents, binds, bone)
            return listOf(HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT).mapNotNull { slot ->
                val foot = bones.firstOrNull { HumanoidBone.fromName(it.name) == slot } ?: return@mapNotNull null
                val toes = foot.children.firstOrNull() ?: return@mapNotNull null
                val shin = parents[foot.index].takeIf { it >= 0 && parents[it] >= 0 } ?: return@mapNotNull null
                val ankle = at(foot.index).getTranslation(Vector3f())
                val ahead = at(toes.index).getTranslation(Vector3f()).sub(ankle).setComponent(1, 0f)
                at(parents[shin]).invert().transformDirection(ahead)
                val side = ahead.cross(binds[shin].getTranslation(Vector3f()))
                if (side.lengthSquared() > 0f) Knee(parents[shin], shin, foot.index, side.normalize()) else null
            }
        }
    }
}
