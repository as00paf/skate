package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import kotlinx.serialization.Serializable
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

/** The body crosses at the speed of the run: where he starts and lands says how long the vault takes. */
@Serializable
data class VaultTuning(
    /** m/s: a slower run, or none, still crosses this fast. */
    @field:Range(min = 0.5) var minSpeed: Float = 2.2f,
    /** Feet over the top; metres. */
    @field:Range(min = 0.0, max = 1.0) var clearance: Float = 0.15f,
    /** Checked along the path before the move starts; metres. */
    @field:Range(min = 0.05) var bodyRadius: Float = 0.25f,
    @field:Range(min = 0.1) var bodyHeight: Float = 1.7f,
    /** Metres along the top edge. */
    @field:Range(min = 0.0, max = 1.0) var handSpread: Float = 0.2f,
) {
    companion object {
        /** Metres, so the ground under the feet is not a hit. */
        const val CHECK_LIFT = 0.05f
    }
}

enum class VaultRefusal {
    NO_LANDING,

    /** A beam above the box, a wall behind it. */
    BLOCKED,
}

/** [path] is in world space, by time. */
class VaultPlan(
    val path: List<WarpPoint>,
    /** When the hands push off the top. */
    val plantTime: Float,
    val leftHand: Vector3f,
    val rightHand: Vector3f,
    val obstacle: GameObject?,
    /** The run-up's speed along the move's heading. */
    val exitVelocity: Vector3f,
) {
    /** [yaw], turned with the obstacle since. */
    var facing: Float = path.last().yaw
        internal set

    /** How the clip plays along the path; null without one. */
    var pose: VaultPose? = null
        internal set

    val duration: Float get() = path.last().time

    /** Square to the obstacle's face; radians, 0 = +Z. */
    val yaw: Float get() = path.last().yaw

    val landing: Vector3f get() = path.last().position
}

/**
 * The part of a clip that fits a vault of [duration] seconds with the hands down at [plantTime]: never faster than
 * [RUN_UP_PACE] before and [MAX_PACE] after, so a short vault leaves out the clip's first and last frames.
 */
class VaultPose private constructor(
    private val plantTime: Float,
    private val duration: Float,
    private val plant: Float,
) {
    private var start = 0f
    private var end = 0f

    /** Metres the hips stand off the body, by time. */
    var hips: List<WarpPoint> = emptyList()
        private set

    /** Seconds into the clip. */
    fun clipTime(time: Float): Float =
        if (time <= plantTime) {
            start + (plant - start) * time / plantTime
        } else {
            plant + (end - plant) * (time - plantTime) / (duration - plantTime)
        }

    companion object {
        /** Null when [clip] does not say where its hand is on the box and where it lands. */
        internal fun of(clip: MoveClip, plan: VaultPlan, top: Float): VaultPose? {
            val push = clip.window(VaultPlanner.PLANT)
            val land = clip.window(VaultPlanner.LAND)
            if (push == null || land == null) return null
            val pose = VaultPose(plan.plantTime, plan.duration, push.end)
            pose.start = maxOf(push.start, push.end - RUN_UP_PACE * plan.plantTime)
            pose.end = minOf(land.end, push.end + MAX_PACE * (plan.duration - plan.plantTime))
            pose.hips = plan.path.map { p ->
                WarpPoint(p.time, Vector3f(0f, pose.height(clip, plan, top, p.time) - p.position.y, 0f))
            }
            return pose
        }

        const val MAX_PACE = 2.2f

        /** Faster, and the arms jump as the vault takes over from the run. */
        const val RUN_UP_PACE = 1.4f

        /** Metres in the shipped clip as the hands push off, from the height of the hips at rest. */
        private const val HIPS_OVER_TOP = 0.6f - 0.97f
    }

    /** The clip's own rise and fall, bent so the hips pass low over [top] and land with the body. */
    private fun height(clip: MoveClip, plan: VaultPlan, top: Float, time: Float): Float {
        val from = clip.at(start).y
        val ground = plan.path.first().position.y
        val atPlant = top + HIPS_OVER_TOP - (clip.at(plant).y - from) - ground
        val atEnd = plan.landing.y - ground
        val up = MotionWarp.progress(0f, plantTime, time)
        val down = MotionWarp.progress(plantTime, duration, time)
        return ground + clip.at(clipTime(time)).y - from + atPlant * up + (atEnd - atPlant) * down
    }
}

class VaultRun(val feet: Vector3f, val speed: Float)

class VaultResult(val plan: VaultPlan?, val refusal: VaultRefusal?)

/** Pure over [ScenePhysicsQueries], so a fake world tests it. */
object VaultPlanner {

    /** On the far landing of [reading], else on the near one; only the vaulted obstacle may be touched. */
    fun plan(
        run: VaultRun, reading: TraversalResult, tuning: VaultTuning, clip: MoveClip?, probe: Probe,
    ): VaultResult {
        val crossing = Crossing.of(run, reading, tuning) ?: return VaultResult(null, VaultRefusal.NO_LANDING)
        val plan = listOfNotNull(reading.landing, reading.nearLanding).map(crossing::to)
            .firstOrNull { !blocked(it, tuning, probe) }
        if (plan != null) plan.pose = clip?.let { VaultPose.of(it, plan, reading.edge.y) }
        return VaultResult(plan, if (plan == null) VaultRefusal.BLOCKED else null)
    }

    private class Crossing(
        private val run: VaultRun, private val reading: TraversalResult, private val tuning: VaultTuning,
        private val forward: Vector3f,
    ) {
        private val speed = maxOf(run.speed, tuning.minSpeed, MIN_SPEED)
        private val hand = minOf(reading.depth / 2f, HAND_INSET)
        private val edge = ahead(reading.edge)

        /** Metres from the start at which the hands push off. */
        private val push = (edge + hand - BEHIND_HANDS + speed * SHOWN_LATE).coerceAtLeast(MIN_PUSH)

        private fun ahead(point: Vector3f) = Vector3f(point).sub(run.feet).dot(forward)

        /** At one speed all the way, up before the near edge and down past the far one. */
        fun to(landing: Vector3f): VaultPlan {
            val length = maxOf(ahead(landing), push + MIN_PUSH)
            val yaw = MotionMath.yawOfDirection(forward)
            val right = LedgePlanner.rightOf(forward)
            val aside = Vector3f(landing).sub(run.feet).dot(right)
            val top = reading.edge.y + tuning.clearance
            val risen = (edge - tuning.bodyRadius / 2f).coerceIn(push * EARLIEST_UP, push)
            val falls = (edge + reading.depth + tuning.bodyRadius / 2f).coerceIn(push, length - MIN_PUSH / 2f)
            val path = (0..PATH_POINTS).map { i ->
                val z = length * i / PATH_POINTS
                val at = Vector3f(run.feet).fma(z, forward).fma(aside * MotionWarp.ease(z / push), right)
                at.y = if (z <= push) {
                    run.feet.y + (top - run.feet.y) * MotionWarp.ease(z / risen)
                } else {
                    top + (landing.y - top) * MotionWarp.progress(falls, length, z)
                }
                WarpPoint(z / speed, at, yaw)
            }
            val hands = Vector3f(reading.edge).fma(hand, forward)
            return VaultPlan(
                path = path, plantTime = push / speed,
                leftHand = Vector3f(hands).fma(-tuning.handSpread, right),
                rightHand = Vector3f(hands).fma(tuning.handSpread, right),
                obstacle = reading.gameObject,
                exitVelocity = Vector3f(forward).mul(run.speed.coerceAtLeast(0f)),
            )
        }

        companion object {
            /** Null without a landing or a face to cross. */
            fun of(run: VaultRun, reading: TraversalResult, tuning: VaultTuning): Crossing? {
                val forward = Vector3f(reading.wallNormal).negate().setComponent(1, 0f)
                if (reading.landing == null || forward.lengthSquared() < MIN_FACE) return null
                return Crossing(run, reading, tuning, forward.normalize())
            }
        }
    }

    private fun blocked(plan: VaultPlan, tuning: VaultTuning, probe: Probe): Boolean {
        val half = tuning.bodyHeight / 2f
        val shape = ColliderShape.Box(Vector3f(tuning.bodyRadius, half, tuning.bodyRadius))
        val rotation = Quaternionf().rotateY(plan.yaw)
        val center = Vector3f()
        return plan.path.drop(1).any { p ->
            center.set(p.position).add(0f, half + VaultTuning.CHECK_LIFT, 0f)
            probe.queries.overlap(shape, center, rotation, probe.layerMask, probe.exclude).any { it !== plan.obstacle }
        }
    }

    /** 1 around the plant, eased from and to 0 on either side; the clip's own hand weights apply on top. */
    fun handWeight(plan: VaultPlan, time: Float): Float {
        val away = abs(time - plan.plantTime) / plan.duration
        return MotionWarp.ease(1f - (away - HAND_HOLD) / HAND_REACH)
    }

    /** The clip's windows use the same names. */
    const val PLANT = "plant"
    const val LAND = "land"

    private const val PATH_POINTS = 32
    private const val MIN_FACE = 1e-8f
    private const val MIN_SPEED = 0.5f

    /** Metres; keeps the times of a vault started on the edge apart. */
    private const val MIN_PUSH = 0.2f

    /** Of the way to the push. */
    private const val EARLIEST_UP = 0.4f

    /** Metres, at most. */
    private const val HAND_INSET = 0.15f

    /** Metres from the body to the hands as they push off. */
    private const val BEHIND_HANDS = 0.1f

    /** Seconds the drawn body is behind the move, at 60 frames a second. */
    private const val SHOWN_LATE = 2f / 60f

    /** Shares of the vault. */
    private const val HAND_HOLD = 0.1f
    private const val HAND_REACH = 0.2f
}
