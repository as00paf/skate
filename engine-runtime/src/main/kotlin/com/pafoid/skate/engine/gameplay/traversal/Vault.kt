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

/** The move follows a path authored for a nominal box ([NOMINAL_HEIGHT] by [NOMINAL_DEPTH] m), warped onto the real one. */
@Serializable
data class VaultTuning(
    /** At [authoredSpeed]. */
    @field:Range(min = 0.1) var durationSec: Float = 0.55f,
    /** End of the "plant" warp window. */
    @field:Range(min = 0.1, max = 0.9) var plantFraction: Float = 0.45f,
    /** Metres. */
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
    val landing: Vector3f get() = path.last().position
}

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
                // Held over the top, then down: the feet clear the far edge before they drop.
                plantY * cos(HALF_PI * u * u) to plantZ + (landZ - plantZ) * u
            }
            WarpPoint(t, Vector3f(0f, y, z))
        }
    }

    /** Warped so the feet pass [VaultTuning.clearance] over the top's middle; only the vaulted obstacle may be touched. */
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

    /** 1 at the plant, fading out over [HAND_WINDOW] either side. */
    fun handWeight(plan: VaultPlan, time: Float): Float {
        val window = plan.duration * HAND_WINDOW
        return (1f - abs(time - plan.plantTime) / window).coerceIn(0f, 1f)
    }

    /** The clip's windows use the same names. */
    const val PLANT = "plant"
    const val LAND = "land"

    private const val HALF_PI = (PI / 2).toFloat()
    /** Metres: a miss this large means the warp limits cut the path short. */
    private const val REACH_TOLERANCE = 0.02f
    /** Metres, at most. */
    private const val HAND_INSET = 0.15f
    private const val HAND_WINDOW = 0.25f
}
