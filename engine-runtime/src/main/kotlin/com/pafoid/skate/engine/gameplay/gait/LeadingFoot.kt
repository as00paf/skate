package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import org.joml.Matrix4f
import org.joml.Vector3f

/** Which foot leads into a move whose clip may be played mirrored. */
internal object LeadingFoot {
    /**
     * True when the feet of the [shown] pose, seen from the hips, have less far to go to the mirrored [clip] than to
     * [clip] itself, [seconds] into it. Leaves [skeleton] in the clip's pose.
     */
    fun mirrored(clip: Animation, seconds: Float, shown: Array<Matrix4f>, skeleton: Skeleton): Boolean {
        val legs = LegIk.humanoid().mapNotNull { FootIkLegs.resolve(it, skeleton) }
        if (legs.size < 2) return false
        val now = feet(shown, legs, skeleton)
        clip.update(seconds, skeleton)
        val goal = feet(Array(shown.size) { skeleton.bones[it]?.localTransform ?: Matrix4f() }, legs, skeleton)
        val flipped = goal.reversed().map { Vector3f(-it.x, it.y, it.z) }
        return farthest(now, flipped) < farthest(now, goal)
    }

    private fun farthest(from: List<Vector3f>, to: List<Vector3f>) = from.indices.maxOf { from[it].distance(to[it]) }

    private fun feet(pose: Array<Matrix4f>, legs: List<LegIk>, skeleton: Skeleton): List<Vector3f> {
        val parents = IkPass.parentsOf(skeleton)
        fun at(bone: Int) = IkSolvers.globalOf(parents, pose, bone).getTranslation(Vector3f())
        return legs.map { leg ->
            val hips = skeleton.getBoneByName(leg.rootBone)?.let { parents[it.index] } ?: -1
            val foot = skeleton.getBoneByName(leg.endBone)?.index ?: -1
            if (hips < 0 || foot < 0) Vector3f() else at(foot).sub(Vector3f(at(hips)).setComponent(1, 0f))
        }
    }
}
