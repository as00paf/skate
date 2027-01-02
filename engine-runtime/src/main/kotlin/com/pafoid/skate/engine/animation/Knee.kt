package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * The knee over bone [shin]. Two poses that bend it forward can have one between them that bends it backward: [keep]
 * takes that out of a fade. [side] is what it bends around, in the frame of the thigh.
 */
internal class Knee private constructor(private val shin: Int, private val foot: Int, private val side: Vector3f) {
    private val along = Vector3f()
    private val below = Vector3f()
    private val turn = Quaternionf()

    /** Radians from a straight leg; the heel goes back. */
    fun bend(pose: Array<Matrix4f>): Float {
        pose[shin].getTranslation(along).normalize()
        pose[shin].transformDirection(pose[foot].getTranslation(below)).normalize()
        val straight = along.dot(below)
        val angle = atan2(along.cross(below).dot(side), straight)
        return if (angle < FARTHEST_BACK) angle + FULL_TURN else angle
    }

    /**
     * [left] of the fade, 1 to 0, [from] the bend it started with to that of the clip, [to]. It straightens from
     * [last], [dt] seconds ago, no faster than it can still stop.
     */
    @Suppress("LongParameterList")
    fun keep(pose: Array<Matrix4f>, left: Float, from: Float, to: Float, last: Float, dt: Float) {
        val least = minOf(from, EASY) * left + minOf(to, EASY) * (1f - left)
        val now = bend(pose)
        val slower = BRAKING / maxOf(left, TINY) * dt
        val room = (last - least).coerceAtLeast(0f)
        val fastest = sqrt(slower * slower / 4f + 2f * slower / dt * room) - slower / 2f
        val kept = maxOf(now, least, last - fastest * dt)
        if (kept <= now) return
        val moved = turn.rotationAxis(kept - now, side.x, side.y, side.z)
        pose[shin].getTranslation(along)
        pose[shin].setTranslation(0f, 0f, 0f).rotateLocal(moved).setTranslation(along)
    }

    companion object {
        /** Radians. */
        private const val EASY = 0.08f
        private const val FULL_TURN = (2.0 * Math.PI).toFloat()

        /** Radians per second squared; more as the clip takes over. */
        private const val BRAKING = 400f
        private const val TINY = 1e-3f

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
                if (side.lengthSquared() > 0f) Knee(shin, foot.index, side.normalize()) else null
            }
        }
    }
}
