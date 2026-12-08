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
import kotlin.math.cos
import kotlin.math.sin

/**
 * How a vault moves the body (GPL-55, ANI-33 §3, §4.4). The move follows a root path authored for a nominal box
 * ([NOMINAL_HEIGHT] m high, [NOMINAL_DEPTH] m deep, at the bands' contact distance), warped onto the real one.
 */
@Serializable
data class VaultTuning(
    /** Seconds the move takes at [authoredSpeed]. */
    @field:Range(min = 0.1) var durationSec: Float = 0.7f,
    /** Share of the move at which the hands are planted on the top (end of the "plant" warp window). */
    @field:Range(min = 0.1, max = 0.9) var plantFraction: Float = 0.45f,
    /** How far the feet pass above the top, in metres. */
    @field:Range(min = 0.0, max = 1.0) var clearance: Float = 0.15f,
    /** Run-up speed (m/s) the move is timed for; a faster run plays it faster, a slower one slower, within the rates. */
    @field:Range(min = 0.1) var authoredSpeed: Float = 3f,
    @field:Range(min = 0.1) var minRate: Float = 0.75f,
    @field:Range(min = 0.1) var maxRate: Float = 2.5f,
    /** How far the warp may bend the authored path, as a share of each window's movement (ANI-47 `WarpLimits.stretch`). */
    @field:Range(min = 0.0, max = 3.0) var maxStretch: Float = 0.75f,
    /** The body checked along the path before the move starts: radius and height in metres. */
    @field:Range(min = 0.05) var bodyRadius: Float = 0.25f,
    @field:Range(min = 0.1) var bodyHeight: Float = 1.7f,
    /** Half the distance between the hands along the top edge, in metres. */
    @field:Range(min = 0.0, max = 1.0) var handSpread: Float = 0.2f,
) {
    /** The playback rate for a run-up at [speed] m/s. */
    fun rate(speed: Float): Float {
        val low = minRate.coerceAtLeast(0.1f)
        return (speed / authoredSpeed.coerceAtLeast(0.1f)).coerceIn(low, maxRate.coerceAtLeast(low))
    }

    companion object {
        const val NOMINAL_HEIGHT = 1f
        const val NOMINAL_DEPTH = 0.4f
        /** Points of the authored path. */
        const val PATH_POINTS = 24
        /** The body check starts this far above the path, so the ground under the feet is not a hit (m). */
        const val CHECK_LIFT = 0.05f
    }
}

/** Why a vault the sensor offered was not started. */
enum class VaultRefusal {
    /** No landing point behind the obstacle. */
    NO_LANDING,

    /** The warp could not bend the authored path onto the hand plant or the landing within [VaultTuning.maxStretch]. */
    WARP,

    /** The body would pass through or land in something else (a beam above the box, a wall behind it). */
    BLOCKED,
}

/** A vault ready to play: the warped feet [path] (world, by time), the hand goals and the velocity it leaves with. */
class VaultPlan(
    val path: List<WarpPoint>,
    val duration: Float,
    val plantTime: Float,
    /** Playback rate (see [VaultTuning.rate]). */
    val rate: Float,
    /** Heading of the move, square to the obstacle's face (radians, 0 = +Z). */
    val yaw: Float,
    val leftHand: Vector3f,
    val rightHand: Vector3f,
    val obstacle: GameObject?,
    /** Horizontal velocity on landing: the run-up's speed along the move's heading. */
    val exitVelocity: Vector3f,
) {
    val landing: Vector3f get() = path.last().position
}

/** A [VaultPlan], or why there is none. */
class VaultResult(val plan: VaultPlan?, val refusal: VaultRefusal?)

/** Plans a vault (pure, over [ScenePhysicsQueries] for the body check, so a fake world tests it). */
object VaultPlanner {

    /** The warp windows of the authored path: take-off to hand plant, then hand plant to landing. */
    fun windows(tuning: VaultTuning): List<WarpWindow> {
        val plant = tuning.durationSec * tuning.plantFraction
        return listOf(
            WarpWindow(PLANT, 0f, plant, horizontal = true, vertical = true, yaw = false),
            WarpWindow(LAND, plant, tuning.durationSec, horizontal = true, vertical = true, yaw = false),
        )
    }

    /**
     * The authored feet path in the move's frame (feet at the origin, facing +Z) over the nominal box: forward at an
     * even pace, rising early (it clears the near edge) to [VaultTuning.clearance] over the top at the plant, held there
     * past the far edge, then down to the landing.
     */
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
                // Held over the top, then down: the feet clear the far edge before they drop.
                plantY * cos(HALF_PI * u * u) to plantZ + (landZ - plantZ) * u
            }
            WarpPoint(t, Vector3f(0f, y, z))
        }
    }

    /**
     * Plans a vault over the sensor's [reading] for feet at [feet] running at [speed] m/s. The authored path is placed
     * at the feet, square to the obstacle's face, and warped so the feet pass [VaultTuning.clearance] over the middle of
     * the top at the plant and land on the reading's landing point. The body is then checked along the warped path
     * ([ScenePhysicsQueries.overlap]); only the vaulted obstacle may be touched.
     */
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
        val landing = reading.landing ?: return VaultResult(null, VaultRefusal.NO_LANDING)
        val forward = Vector3f(reading.wallNormal).negate().setComponent(1, 0f)
        if (forward.lengthSquared() < 1e-8f) return VaultResult(null, VaultRefusal.NO_LANDING)
        forward.normalize()
        val yaw = MotionMath.yawOfDirection(forward)
        // Right-handed, +Y up: facing +Z, the right hand is toward -X.
        val right = Vector3f(-forward.z, 0f, forward.x)

        val authored = authoredPath(tuning, bands).map { p ->
            WarpPoint(p.time, Vector3f(feet).fma(p.position.x, right).add(0f, p.position.y, 0f).fma(p.position.z, forward), yaw)
        }
        val top = Vector3f(reading.edge).fma(reading.depth / 2f, forward)
        val plantTarget = Vector3f(top.x, reading.edge.y + tuning.clearance, top.z)
        val windows = windows(tuning)
        val targets = mapOf(PLANT to WarpPoint(windows[0].end, plantTarget, yaw), LAND to WarpPoint(windows[1].end, Vector3f(landing), yaw))
        val limits = WarpLimits(stretch = tuning.maxStretch, maxYawDegrees = 180f)
        val path = MotionWarp.solve(authored, windows, targets, limits)
        if (MotionWarp.sample(path, windows[0].end).position.distance(plantTarget) > REACH_TOLERANCE ||
            path.last().position.distance(landing) > REACH_TOLERANCE
        ) {
            return VaultResult(null, VaultRefusal.WARP)
        }
        if (blocked(path, yaw, tuning, reading.gameObject, queries, layerMask, exclude)) return VaultResult(null, VaultRefusal.BLOCKED)

        val hand = minOf(reading.depth / 2f, HAND_INSET)
        val handCenter = Vector3f(reading.edge).fma(hand, forward)
        val plan = VaultPlan(
            path = path, duration = tuning.durationSec, plantTime = windows[0].end, rate = tuning.rate(speed), yaw = yaw,
            leftHand = Vector3f(handCenter).fma(-tuning.handSpread, right),
            rightHand = Vector3f(handCenter).fma(tuning.handSpread, right),
            obstacle = reading.gameObject,
            exitVelocity = Vector3f(forward).mul(speed.coerceAtLeast(0f)),
        )
        return VaultResult(plan, null)
    }

    /** Whether the body, stood at each point of [path], overlaps anything but [obstacle]. */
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

    /** The weight of the hand goals at [time] of a [plan]: 1 at the plant, fading out over [HAND_WINDOW] either side. */
    fun handWeight(plan: VaultPlan, time: Float): Float {
        val window = plan.duration * HAND_WINDOW
        return (1f - kotlin.math.abs(time - plan.plantTime) / window).coerceIn(0f, 1f)
    }

    /** Warp window and target names (the clip's windows use the same names, ANI-33 §4.2). */
    const val PLANT = "plant"
    const val LAND = "land"

    private const val HALF_PI = (PI / 2).toFloat()
    /** A warped path that misses a target by more than this was cut short by the warp limits (m). */
    private const val REACH_TOLERANCE = 0.02f
    /** How far in from the near edge the hands land, at most (m). */
    private const val HAND_INSET = 0.15f
    /** Share of the move over which the hand goals fade in before the plant and out after it. */
    private const val HAND_WINDOW = 0.25f
}
