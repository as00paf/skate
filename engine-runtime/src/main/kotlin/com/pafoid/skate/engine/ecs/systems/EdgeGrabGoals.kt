package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.traversal.DrawnHand
import com.pafoid.skate.engine.gameplay.traversal.TraversalGoals
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

private val HANDS = listOf(TraversalGoals.LEFT_HAND, TraversalGoals.RIGHT_HAND)

/** The hands from where they are drawn to the edge he grabs, in place of the clip's way there. */
internal fun setGrabGoals(go: GameObject, c: TraversalComponent, ik: IkSetup) {
    val hold = c.hold
    val path = c.path
    val world = go.getComponent<Transform>()?.worldMatrix
    if (hold == null || path == null || world == null) return
    val feet = world.getTranslation(Vector3f())
    val goals = c.edgeHands.grabbing(c, hold, path.duration, feet, drawnHands(go, world))
    if (goals.isEmpty()) HANDS.forEach(ik::clearGoal)
    goals.forEach {
        val goal = ik.setGoal(it.name, it.position, it.rotation, it.weight)
        goal.pole = it.bend
        goal.atOnce = true
    }
}

private fun drawnHands(go: GameObject, world: Matrix4f): Map<String, DrawnHand> {
    val pose = go.getComponent<SkeletonComponent>()?.pose ?: return emptyMap()
    val parents = IkPass.parentsOf(pose.skeleton)
    fun place(bone: Int) = Matrix4f(world).mul(pose.globalTransforms[bone])
    return TraversalGoals.limbBones(pose.skeleton).filterKeys { it in HANDS }.mapValues { (_, bone) ->
        val hand = place(bone)
        val lower = parents[bone].coerceAtLeast(0)
        val elbow = place(lower).getTranslation(Vector3f())
        val shoulder = place(parents[lower].coerceAtLeast(0)).getTranslation(Vector3f())
        val turn = hand.getUnnormalizedRotation(Quaternionf()).normalize()
        DrawnHand(hand.getTranslation(Vector3f()), turn, elbow, shoulder)
    }
}
