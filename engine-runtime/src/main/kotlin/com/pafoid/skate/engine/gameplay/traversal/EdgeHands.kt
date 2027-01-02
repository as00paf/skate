package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import org.joml.Quaternionf
import org.joml.Vector3f

/** The hands on an edge. As a hang goes over to a shimmy or back they reach for their new places, and do not jump. */
internal class EdgeHands {
    private val last = HashMap<String, Vector3f>()
    private val behind = HashMap<String, Vector3f>()
    private var pose = ""
    private var seconds = 0f
    private var turned = 0f

    /** [goals] with the hands where the braced [clip] has them, if he shows one; else both stay on the edge. */
    fun place(
        c: TraversalComponent, hold: LedgeHold, clip: MoveClip?, goals: List<TraversalGoal>, dt: Float,
    ): List<TraversalGoal> {
        if (c.state != TraversalState.HANG && c.state != TraversalState.SHIMMY) {
            clear()
            return goals
        }
        val own = clip?.takeIf { c.pose in BRACED }
        val clipHands = own?.hands
        val (onEdge, rest) = goals.partition { it.name in HANDS }
        val hands = when {
            own == null || clipHands == null -> onEdge
            c.state == TraversalState.HANG -> holding(hold, clipHands, c.ledgeTuning)
            else -> walking(hold, clipHands, TraversalPose.clipTime(c, own), c.ledgeTuning)
        }
        return reach(c.poseName, hands, dt) + rest
    }

    /**
     * The [goals] of [pose], from where the hands were in the pose before it. A hand turns as its goal says only once
     * the clip that had it before has faded out: then it lies like that already.
     */
    private fun reach(pose: String, goals: List<TraversalGoal>, dt: Float): List<TraversalGoal> {
        if (pose != this.pose) {
            this.pose = pose
            seconds = 0f
            goals.forEach { goal ->
                last[goal.name]?.let { behind[goal.name] = Vector3f(it).sub(goal.position) }
            }
        }
        seconds += dt
        turned = if (goals.all { it.rotation != null }) turned + dt else 0f
        val left = 1f - MotionWarp.ease(seconds / REACH_SECONDS)
        return goals.map { goal ->
            val at = Vector3f(goal.position).fma(left, behind[goal.name] ?: ZERO)
            last[goal.name] = Vector3f(at)
            TraversalGoal(goal.name, at, goal.weight, goal.rotation.takeIf { turned > FADED_SECONDS })
        }
    }

    /** From [places], by goal name, to where the hands were last. */
    fun off(places: Map<String, Vector3f>): Map<String, Vector3f> =
        places.mapNotNull { (name, at) -> last[name]?.let { name to Vector3f(it).sub(at) } }.toMap()

    fun clear() {
        last.clear()
        behind.clear()
        pose = ""
        turned = 0f
    }

    private companion object {
        const val REACH_SECONDS = 0.15f
        const val FADED_SECONDS = 0.3f
        val ZERO = Vector3f()
        val HANDS = setOf(TraversalGoals.LEFT_HAND, TraversalGoals.RIGHT_HAND)
        val BRACED = setOf(
            TraversalComponent.HANG_BRACED, TraversalComponent.SHIMMY_BRACED, TraversalComponent.SHIMMY_BRACED_LEFT,
        )

        /** Both hands hold the edge, turned as in [clip]. */
        fun holding(hold: LedgeHold, clip: ClipHands, tuning: LedgeTuning): List<TraversalGoal> {
            val (left, right) = clip.both(0f)
            return listOf(
                goal(TraversalGoals.LEFT_HAND, hold.leftHand(tuning), left, hold.handNormal(-tuning.handSpread)),
                goal(TraversalGoals.RIGHT_HAND, hold.rightHand(tuning), right, hold.handNormal(tuning.handSpread)),
            )
        }

        /**
         * Hand over hand along the edge, as [clip] has them at [time]: the lower hand holds the edge, and the other one
         * is as far off it as in the clip.
         */
        fun walking(hold: LedgeHold, clip: ClipHands, time: Float, tuning: LedgeTuning): List<TraversalGoal> {
            val (left, right) = clip.both(time)
            val holds = (if (left.place.y <= right.place.y) left else right).place
            return listOf(TraversalGoals.LEFT_HAND to left, TraversalGoals.RIGHT_HAND to right).map { (name, hand) ->
                val at = hand.place
                val normal = hold.handNormal(-at.x)
                val place = hold.hand(-at.x, tuning).add(0f, at.y - holds.y, 0f).fma(holds.z - at.z, normal)
                goal(name, place, hand, normal)
            }
        }

        fun goal(name: String, place: Vector3f, hand: ClipHand, normal: Vector3f): TraversalGoal {
            val yaw = MotionMath.yawOfDirection(Vector3f(normal).negate())
            return TraversalGoal(name, place, 1f, Quaternionf().rotateY(yaw).mul(hand.turn))
        }
    }
}
