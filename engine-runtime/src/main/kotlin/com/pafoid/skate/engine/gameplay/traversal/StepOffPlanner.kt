package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.sqrt

/** Where the bars end or a pole stops, onto a floor in front of him. Pure over [Probe], so a fake world tests it. */
object StepOffPlanner {

    /**
     * The speed (m/s) that lands him on the floor within [OverheadTuning.stepOffReach] of [hold] along [way]: his speed
     * along the bars, with a hop when the floor is too far to fall onto. Null when there is none, or no room on it.
     */
    fun offBars(hold: BarHold, way: Vector3f, t: OverheadTuning, size: LedgeTuning, probe: Probe): Vector3f? {
        val ahead = Ahead(hold.feet(t.handReach), way, size, probe)
        val floor = ahead.floor(NEAREST, t.stepOffReach) ?: return null
        val clear = if (floor.rise > 0f) sqrt(2f * STANDARD_GRAVITY * (floor.rise + CLEARANCE)) else 0f
        val air = (clear + sqrt(clear * clear - 2f * STANDARD_GRAVITY * floor.rise)) / STANDARD_GRAVITY
        return listOf(t.barsSpeed * air, floor.far + size.climbInset)
            .firstOrNull { it >= floor.far + size.bodyRadius && ahead.stand(it, floor.rise) != null }
            ?.let { far ->
                val time = maxOf(air, far / t.barsSpeed.coerceAtLeast(MIN_PACE))
                Vector3f(way).mul(far / time).add(0f, STANDARD_GRAVITY * time / 2f + floor.rise / time, 0f)
            }
    }

    /** Round [hold]'s pole, by the side [stick] leans to, onto a deck behind it that his feet are level with. */
    @Suppress("LongParameterList")
    fun offPole(
        hold: ClimbHold, stick: Vector3f, clip: MoveClip, t: ClimbTuning, size: LedgeTuning, probe: Probe,
    ): ClipMove? {
        val pole = hold.pole?.section ?: return null
        val axis = t.wallGap + pole.depth
        val ahead = Ahead(hold.feet, Vector3f(hold.normal).negate(), size, probe)
        val floor = ahead.floor(axis + pole.depth + CLEARANCE, t.poleDeckReach)
        val stand = floor?.let { ahead.stand(it.far + size.climbInset, it.rise) }
        val right = Vector3f(hold.right).mul(pole.halfWidth + size.bodyRadius)
        val sides = listOf(right, Vector3f(right).negate()).sortedByDescending { stick.dot(it) }
        val side = stand?.let { sides.firstOrNull { ahead.passes(it, axis, stand, hold.obstacle) } }
        return if (side == null) null else roundPole(hold, stand, side, axis, clip, floor.obstacle)
    }

    @Suppress("LongParameterList")
    private fun roundPole(
        hold: ClimbHold, stand: Vector3f, side: Vector3f, axis: Float, clip: MoveClip, deck: GameObject?,
    ): ClipMove {
        val way = Vector3f(hold.normal).negate()
        val far = Vector3f(stand).sub(hold.feet).dot(way)
        val seconds = maxOf(MIN_SECONDS, far / PACE)
        val path = (0..MoveClips.POINTS).map { i ->
            val u = i.toFloat() / MoveClips.POINTS
            WarpPoint(seconds * u, besidePole(hold.feet, stand, side, axis / far, u), hold.yaw)
        }
        return ClipMove(path, seconds, way.mul(far / seconds), obstacle = deck).also {
            it.part = clip.window(MoveClips.TOP)?.let { top -> top.start..top.end }
        }
    }

    /** From rest, and away at the pace of the whole step; beside the pole when [passed] of the way is done. */
    private fun besidePole(from: Vector3f, to: Vector3f, side: Vector3f, passed: Float, u: Float): Vector3f {
        val along = u * u * (2f - u)
        val at = Vector3f(from).lerp(to, along)
        val lifts = if (to.y > from.y) u / LIFTED else (u - LIFTED) / (1f - LIFTED)
        at.y = from.y + (to.y - from.y) * MotionWarp.ease(lifts)
        val out = if (along < passed) along / passed else (1f - along) / (1f - passed)
        return at.fma(MotionWarp.ease(out), side)
    }

    /** A floor [far] metres ahead, [rise] over his feet. */
    private class Floor(val far: Float, val rise: Float, val obstacle: GameObject?)

    /** What is in front of him from [feet] along [way]. */
    private class Ahead(
        private val feet: Vector3f, private val way: Vector3f, private val size: LedgeTuning, private val probe: Probe,
    ) {
        /** The first one from [from] to [reach] metres. */
        fun floor(from: Float, reach: Float): Floor? {
            val steps = ((reach - from) / STEP + ROUNDING).toInt()
            return (0..steps).firstNotNullOfOrNull { floorAt(from + it * STEP) }
        }

        private fun floorAt(far: Float): Floor? {
            val at = Vector3f(feet).fma(far, way)
            return probe.ray(Vector3f(at).add(0f, OVER + CLEARANCE, 0f), Vector3f(at).sub(0f, UNDER, 0f))
                ?.takeIf { it.normal.y >= MIN_FLOOR_UP && it.point.y - feet.y <= OVER }
                ?.let { Floor(far, it.point.y - feet.y, it.gameObject) }
        }

        /** On the same floor, [rise] over his feet; null without room to stand. */
        fun stand(far: Float, rise: Float): Vector3f? = floorAt(far)
            ?.takeIf { abs(it.rise - rise) <= SAME_FLOOR }
            ?.let { Vector3f(feet).fma(far, way).add(0f, it.rise, 0f) }
            ?.takeUnless { blocked(it, null) }

        /** Free beside the pole, which is [axis] ahead, and from there to [stand]. */
        fun passes(side: Vector3f, axis: Float, stand: Vector3f, pole: GameObject?): Boolean {
            val beside = Vector3f(feet).fma(axis, way).add(side).apply { y = maxOf(y, stand.y) }
            return !blocked(beside, pole) && probe.ray(chest(beside), chest(stand)) == null
        }

        private fun blocked(at: Vector3f, pole: GameObject?): Boolean = LedgePlanner.bodyBlocked(
            at, MotionMath.yawOfDirection(way), size, pole, probe.queries, probe.layerMask, probe.exclude,
            ignoreObstacle = pole != null,
        )

        private fun chest(feet: Vector3f) = Vector3f(feet).add(0f, size.bodyHeight / 2f, 0f)
    }

    /** Metres: how far the floor may be over his feet, and under them. */
    private const val OVER = 0.3f
    private const val UNDER = 0.6f

    private const val STEP = 0.05f
    private const val ROUNDING = 0.01f
    private const val NEAREST = 0.05f
    private const val CLEARANCE = 0.05f
    private const val SAME_FLOOR = 0.1f
    private const val MIN_FLOOR_UP = 0.7f

    /** Seconds, and m/s: around a pole. */
    private const val MIN_SECONDS = 0.35f
    private const val PACE = 2.4f
    private const val LIFTED = 0.5f
    private const val MIN_PACE = 0.1f
}

/** Onto the wall's top, or from a pole onto the deck beside it; false when there is none. */
@Suppress("LongParameterList")
internal fun TraversalStep.offTop(
    c: TraversalComponent, body: TraversalBody, hold: ClimbHold, next: Vector3f, input: TraversalInput, dt: Float,
): Boolean = when (hold.kind) {
    ClimbKind.POLE -> stepOffPole(c, body, hold, input, dt)
    else -> overTop(c, body, hold, next, input, dt)
}

/** At the top of a pole, onto the deck in front of it; false when there is none. */
private fun TraversalStep.stepOffPole(
    c: TraversalComponent, body: TraversalBody, hold: ClimbHold, input: TraversalInput, dt: Float,
): Boolean {
    val clip = clipOf(c, TraversalState.STEP_UP.name, MoveClips.STEP_UP)
    val move = StepOffPlanner.offPole(hold, input.move, clip, c.climbTuning, c.ledgeTuning, probeOf(input))
        ?: return false
    c.climbHold = null
    c.approach = null
    c.move = move
    c.state = TraversalState.STEP_UP
    c.pose = ""
    c.time = 0f
    following(c, body, input, dt)
    return true
}

/** One hand stays on the pole for a moment as he goes round it; his elbows and knees bend as seen from his body. */
internal fun TraversalComponent.leavingPole(ik: IkSetup) {
    val path = move?.path ?: return
    val gone = Vector3f(move?.at(time)).sub(path.first().position)
    val right = gone.dot(LedgePlanner.rightOf(MotionMath.directionOfYaw(move?.yaw ?: 0f))) > 0f
    val last = if (right) TraversalGoals.LEFT_HAND else TraversalGoals.RIGHT_HAND
    grips.forEach { grip ->
        val holds = if (grip.name == last) LAST_HAND_SECONDS else LEAVE_SECONDS
        val weight = grip.weight * (1f - MotionWarp.progress(0f, holds, time))
        val goal = ik.setGoal(grip.name, grip.position, grip.rotation, weight)
        goal.pole = grip.bend?.let { Vector3f(it).add(gone) }
        goal.handShape = grip.handShape
    }
}

private const val LAST_HAND_SECONDS = 0.25f
private const val LEAVE_SECONDS = 0.15f
