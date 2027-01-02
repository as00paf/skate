package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * The hands on an edge. They reach for it as he grabs it, and for their new places as a hang goes over to a shimmy or
 * back, and do not jump.
 */
internal class EdgeHands {
    private val last = HashMap<String, Vector3f>()
    private val behind = HashMap<String, Vector3f>()
    private var pose = ""
    private var seconds = 0f
    private var turned = 0f
    private val grab = EdgeReach()
    private var caught = false

    /** [goals] with the hands where the braced [clip] has them, if he shows one; else both stay on the edge. */
    fun place(
        c: TraversalComponent, hold: LedgeHold, clip: MoveClip?, goals: List<TraversalGoal>, dt: Float,
    ): List<TraversalGoal> {
        if (c.state != TraversalState.HANG && c.state != TraversalState.SHIMMY) {
            if (c.state != TraversalState.GRAB) clear()
            return goals
        }
        grab.clear()
        val own = clip?.takeIf { c.pose in BRACED }
        val clipHands = own?.hands
        val (onEdge, rest) = goals.partition { it.name in HANDS }
        val hands = when {
            own == null || clipHands == null -> onEdge
            c.state == TraversalState.HANG -> holding(hold, clipHands, c.ledgeTuning)
            else -> walking(hold, clipHands, TraversalPose.clipTime(c, own), c.ledgeTuning)
        }
        caught = caught && c.state == TraversalState.HANG && c.time < SETTLED_SECONDS
        if (caught) hands.forEach { it.position.y += over(c.time) }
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

    /**
     * While he grabs the edge of [hold] in [duration] seconds: the hands on their way there, from where they are [drawn]
     * on the body at [feet]. Empty in the first frame.
     */
    fun grabbing(
        c: TraversalComponent, hold: LedgeHold, duration: Float, feet: Vector3f, drawn: Map<String, DrawnHand>,
    ): List<TraversalGoal> {
        if (!grab.follow(feet, drawn, c.time)) return emptyList()
        val tuning = c.ledgeTuning
        val hang = c.catches?.takeIf { it.turnsHands }?.clip?.hands
        val onEdge = if (hang != null) {
            holding(hold, hang, tuning)
        } else {
            listOf(
                TraversalGoal(TraversalGoals.LEFT_HAND, hold.leftHand(tuning), 1f),
                TraversalGoal(TraversalGoals.RIGHT_HAND, hold.rightHand(tuning), 1f),
            )
        }
        pose = c.poseName
        seconds = REACH_SECONDS
        behind.clear()
        turned = if (hang != null) FADED_SECONDS else 0f
        caught = true
        return onEdge.map { goal ->
            goal.position.y += over(0f)
            grab.toward(goal, hold.normal, c.time, duration).also { last[it.name] = Vector3f(it.position) }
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
        grab.clear()
        caught = false
    }

    private companion object {
        const val REACH_SECONDS = 0.15f
        const val FADED_SECONDS = 0.3f

        /** Metres over its place a hand comes to rest on, and seconds after the catch: the fingers open only then. */
        const val OVER = 0.015f
        const val OPEN_SECONDS = 0.2f
        const val SETTLED_SECONDS = 0.35f

        fun over(time: Float) = OVER * (1f - MotionWarp.progress(OPEN_SECONDS, SETTLED_SECONDS, time))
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
