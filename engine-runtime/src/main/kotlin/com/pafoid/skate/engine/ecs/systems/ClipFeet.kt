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
    private val skeleton = skeletonComponent.pose.skeleton
    private val parents = IkPass.parentsOf(skeleton)
    private val locals = skeletonComponent.pose.localTransforms.let { shown ->
        animator.ik.sourcePose?.takeIf { it.size == shown.size } ?: shown
    }

    /** The hips are [hipDrop] metres too high to reach [ankle]. */
    class Goal(val ankle: Vector3f, val turn: Quaternionf, val hipDrop: Float)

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
        val goal = leaned.getTranslation(Vector3f())
        return Goal(goal, leaned.getUnnormalizedRotation(Quaternionf()).normalize(), hipDrop(from, goal, reach))
    }

    private fun hipDrop(hip: Vector3f, ankle: Vector3f, reach: Float): Float {
        val aside = (hip.x - ankle.x) * (hip.x - ankle.x) + (hip.z - ankle.z) * (hip.z - ankle.z)
        val height = sqrt((reach * reach - aside).coerceAtLeast(0f))
        return (hip.y - ankle.y - height).coerceAtLeast(0f)
    }

    private companion object {
        const val BONES = 3
    }
}
