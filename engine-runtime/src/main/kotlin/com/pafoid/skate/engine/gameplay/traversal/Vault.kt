package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpLimits
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.animation.WarpWindow
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import kotlinx.serialization.Serializable
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The move follows its clip's path, else one authored for a nominal box ([NOMINAL_HEIGHT] by [NOMINAL_DEPTH] m), warped
 * onto the real one.
 */
@Serializable
data class VaultTuning(
    /** At [authoredSpeed]. */
    @field:Range(min = 0.1) var durationSec: Float = 0.55f,
    /** End of the "plant" warp window, without a clip. */
    @field:Range(min = 0.1, max = 0.9) var plantFraction: Float = 0.45f,
    /** Feet over the top, without a clip; metres. */
    @field:Range(min = 0.0, max = 1.0) var clearance: Float = 0.15f,
    /** m/s; a faster run plays it faster, within the rates. */
    @field:Range(min = 0.1) var authoredSpeed: Float = 3f,
    @field:Range(min = 0.1) var minRate: Float = 0.75f,
    @field:Range(min = 0.1) var maxRate: Float = 2.5f,
    /** Share of each window's movement. */
    @field:Range(min = 0.0, max = 3.0) var maxStretch: Float = 0.75f,
    /** Checked along the path before the move starts; metres. */
    @field:Range(min = 0.05) var bodyRadius: Float = 0.25f,
    @field:Range(min = 0.1) var bodyHeight: Float = 1.7f,
    /** Metres along the top edge. */
    @field:Range(min = 0.0, max = 1.0) var handSpread: Float = 0.2f,
) {
    fun rate(speed: Float): Float {
        val low = minRate.coerceAtLeast(0.1f)
        return (speed / authoredSpeed.coerceAtLeast(0.1f)).coerceIn(low, maxRate.coerceAtLeast(low))
    }

    companion object {
        const val NOMINAL_HEIGHT = 1f
        const val NOMINAL_DEPTH = 0.4f
        const val PATH_POINTS = 24
        /** Metres, so the ground under the feet is not a hit. */
        const val CHECK_LIFT = 0.05f
    }
}

enum class VaultRefusal {
    NO_LANDING,

    /** Within [VaultTuning.maxStretch]. */
    WARP,

    /** A beam above the box, a wall behind it. */
    BLOCKED,
}

private const val HALF_PI = (PI / 2).toFloat()

/** [path] is in world space, by time. */
class VaultPlan(
    val path: List<WarpPoint>,
    val duration: Float,
    val plantTime: Float,
    val rate: Float,
    /** Square to the obstacle's face; radians, 0 = +Z. */
    val yaw: Float,
    val leftHand: Vector3f,
    val rightHand: Vector3f,
    val obstacle: GameObject?,
    /** The run-up's speed along the move's heading. */
    val exitVelocity: Vector3f,
) {
    /** [yaw], turned with the obstacle since. */
    var facing: Float = yaw
        internal set

    /** The clip's own path, which the pose keeps to; null on the built-in path. */
    var hips: List<WarpPoint>? = null
        internal set

    val landing: Vector3f get() = path.last().position
}

/** The move in its own frame (origin start, facing +Z) and its two windows. */
class VaultPath(
    val points: List<WarpPoint>,
    val windows: List<WarpWindow>,
    /** Where the clip's hips go, for the pose: closer over the box than the body may. */
    val hips: List<WarpPoint>? = null,
) {
    companion object {
        fun builtIn(tuning: VaultTuning, bands: TraversalBands) = VaultPath(
            VaultPlanner.authoredPath(tuning, bands), VaultPlanner.windows(tuning),
        )

        /** Null when [clip] does not say where its hand is on the box and where it lands. */
        fun of(clip: MoveClip, tuning: VaultTuning): VaultPath? {
            val move = clip.fitted(clip.part(TraversalState.VAULT), tuning.durationSec)
            val plant = move.window(VaultPlanner.PLANT)
            val land = move.window(VaultPlanner.LAND)
            if (plant == null || land == null) return null
            val windows = listOf(plant, land).map { it.copy(horizontal = true, vertical = true, yaw = false) }
            val top = VaultTuning.NOMINAL_HEIGHT + tuning.clearance
            val body = move.path.map { p ->
                val height = if (p.time <= plant.end) {
                    MotionWarp.ease(p.time / plant.end / OVER_THE_EDGE)
                } else {
                    val down = (p.time - plant.end) / (land.end - plant.end)
                    1f - MotionWarp.ease((down - OVER_THE_BOX) / (1f - OVER_THE_BOX))
                }
                WarpPoint(p.time, Vector3f(p.position.x, top * height, p.position.z))
            }
            return VaultPath(body, windows, move.path)
        }

        /** Of the way up: from here the body is as high as over the top. */
        private const val OVER_THE_EDGE = 0.75f

        /** Of the way down: the body still over the box, clear of its far side. */
        private const val OVER_THE_BOX = 0.3f

        /** Metres in the shipped clip, at the end of "plant"; its path is that of the feet under the hips at rest. */
        const val HIPS_OVER_TOP = 0.6f - 0.97f
        const val HIPS_PAST_HAND = 0.15f
    }
}

class VaultRun(val feet: Vector3f, val speed: Float)

class VaultResult(val plan: VaultPlan?, val refusal: VaultRefusal?)

/** Pure over [ScenePhysicsQueries], so a fake world tests it. */
object VaultPlanner {

    fun windows(tuning: VaultTuning): List<WarpWindow> {
        val plant = tuning.durationSec * tuning.plantFraction
        return listOf(
            WarpWindow(PLANT, 0f, plant, horizontal = true, vertical = true, yaw = false),
            WarpWindow(LAND, plant, tuning.durationSec, horizontal = true, vertical = true, yaw = false),
        )
    }

    /** Rising early so it clears the near edge, held over the top past the far edge, then down to the landing. */
    fun authoredPath(tuning: VaultTuning, bands: TraversalBands): List<WarpPoint> {
        val duration = tuning.durationSec
        val plantTime = duration * tuning.plantFraction
        val plantZ = bands.vaultContactDistance + VaultTuning.NOMINAL_DEPTH / 2f
        val plantY = VaultTuning.NOMINAL_HEIGHT + tuning.clearance
        val landZ = bands.vaultContactDistance + VaultTuning.NOMINAL_DEPTH + bands.vaultLandingDistance
        return (0..VaultTuning.PATH_POINTS).map { i ->
            val t = duration * i / VaultTuning.PATH_POINTS
            val (y, z) = if (t <= plantTime) {
                val u = t / plantTime
                plantY * sin(HALF_PI * u) to plantZ * u
            } else {
                val u = (t - plantTime) / (duration - plantTime)
                plantY * cos(HALF_PI * u * u) to plantZ + (landZ - plantZ) * u
            }
            WarpPoint(t, Vector3f(0f, y, z))
        }
    }

    fun plan(
        feet: Vector3f,
        speed: Float,
        reading: TraversalResult,
        tuning: VaultTuning,
        bands: TraversalBands,
        queries: ScenePhysicsQueries,
        layerMask: Int,
        exclude: IPhysicsBody3D? = null,
    ): VaultResult {
        val probe = Probe(queries, layerMask, exclude)
        return plan(VaultRun(feet, speed), reading, tuning, VaultPath.builtIn(tuning, bands), probe)
    }

    /** Warped so the body passes the box and lands as [move] says; only the vaulted obstacle may be touched. */
    @Suppress("ReturnCount")
    fun plan(
        run: VaultRun, reading: TraversalResult, tuning: VaultTuning, move: VaultPath, probe: Probe,
    ): VaultResult {
        val landing = reading.landing ?: return VaultResult(null, VaultRefusal.NO_LANDING)
        val forward = Vector3f(reading.wallNormal).negate().setComponent(1, 0f)
        if (forward.lengthSquared() < 1e-8f) return VaultResult(null, VaultRefusal.NO_LANDING)
        forward.normalize()
        val yaw = MotionMath.yawOfDirection(forward)
        val right = Vector3f(-forward.z, 0f, forward.x)

        fun placed(points: List<WarpPoint>) = points.map { p ->
            val at = Vector3f(run.feet).fma(p.position.x, right).add(0f, p.position.y, 0f).fma(p.position.z, forward)
            WarpPoint(p.time, at, yaw)
        }
        val hand = minOf(reading.depth / 2f, HAND_INSET)
        val handCenter = Vector3f(reading.edge).fma(hand, forward)
        val inward = if (move.hips == null) reading.depth / 2f else hand + VaultPath.HIPS_PAST_HAND
        val over = Vector3f(reading.edge).fma(inward, forward)
        val plantTarget = Vector3f(over).add(0f, tuning.clearance, 0f)
        val windows = move.windows
        val limits = WarpLimits(stretch = tuning.maxStretch, maxYawDegrees = 180f)
        fun bent(points: List<WarpPoint>, plant: Vector3f): List<WarpPoint> {
            val targets = mapOf(
                PLANT to WarpPoint(windows[0].end, plant, yaw),
                LAND to WarpPoint(windows[1].end, Vector3f(landing), yaw),
            )
            return MotionWarp.solve(placed(points), windows, targets, limits)
        }
        val path = bent(move.points, plantTarget)
        if (MotionWarp.sample(path, windows[0].end).position.distance(plantTarget) > REACH_TOLERANCE ||
            path.last().position.distance(landing) > REACH_TOLERANCE
        ) {
            return VaultResult(null, VaultRefusal.WARP)
        }
        val obstacle = reading.gameObject
        if (blocked(path, yaw, tuning, obstacle, probe.queries, probe.layerMask, probe.exclude)) {
            return VaultResult(null, VaultRefusal.BLOCKED)
        }

        val plan = VaultPlan(
            path = path, duration = tuning.durationSec, plantTime = windows[0].end, rate = tuning.rate(run.speed), yaw = yaw,
            leftHand = Vector3f(handCenter).fma(-tuning.handSpread, right),
            rightHand = Vector3f(handCenter).fma(tuning.handSpread, right),
            obstacle = obstacle,
            exitVelocity = Vector3f(forward).mul(run.speed.coerceAtLeast(0f)),
        )
        plan.hips = move.hips?.let { bent(it, Vector3f(over).add(0f, VaultPath.HIPS_OVER_TOP, 0f)) }
        return VaultResult(plan, null)
    }

    fun blocked(
        path: List<WarpPoint>, yaw: Float, tuning: VaultTuning, obstacle: GameObject?,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Boolean {
        val half = tuning.bodyHeight / 2f
        val shape = ColliderShape.Box(Vector3f(tuning.bodyRadius, half, tuning.bodyRadius))
        val rotation = Quaternionf().rotateY(yaw)
        val center = Vector3f()
        return path.drop(1).any { p ->
            center.set(p.position).add(0f, half + VaultTuning.CHECK_LIFT, 0f)
            queries.overlap(shape, center, rotation, layerMask, exclude).any { it !== obstacle }
        }
    }

    /** 1 around the plant, 0 from [HAND_WINDOW] either side; the clip's own hand weights apply on top. */
    fun handWeight(plan: VaultPlan, time: Float): Float {
        val window = plan.duration * HAND_WINDOW
        return ((1f - abs(time - plan.plantTime) / window) * HAND_HOLD).coerceIn(0f, 1f)
    }

    /** The clip's windows use the same names. */
    const val PLANT = "plant"
    const val LAND = "land"

    /** Metres: a miss this large means the warp limits cut the path short. */
    private const val REACH_TOLERANCE = 0.02f
    /** Metres, at most. */
    private const val HAND_INSET = 0.15f
    private const val HAND_WINDOW = 0.25f
    private const val HAND_HOLD = 2f
}
