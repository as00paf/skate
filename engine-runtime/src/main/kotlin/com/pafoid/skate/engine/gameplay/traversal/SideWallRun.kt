package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.abs

/** Running along a wall beside the character, in the air. Lengths in metres, speeds in m/s, times in seconds. */
@Serializable
data class SideWallRunTuning(
    var enabled: Boolean = true,
    /** Slower jumps beside a wall just fall. */
    @field:Range(min = 0.0) var minSpeed: Float = 4f,
    /** How far beside the body a wall is run on. */
    @field:Range(min = 0.1) var reach: Float = 0.8f,
    @field:Range(min = 0.0) var maxTime: Float = 1.1f,
    /** Upward speed as the run starts. */
    @field:Range(min = 0.0) var lift: Float = 2f,
    /** The run's own gravity, in m/s², lighter than the world's. */
    @field:Range(min = 0.0) var gravity: Float = 4f,
    /** Jumping off: away from the wall, and up. */
    @field:Range(min = 0.0) var kickOut: Float = 4f,
    @field:Range(min = 0.0) var kickUp: Float = 4.5f,
)

/** [normal] points from the wall to the character; [along] is the run's horizontal direction on the wall. */
class SideRun(val normal: Vector3f, val along: Vector3f, var speed: Float, var rise: Float) {
    /** The wall is on the character's left. */
    val leftSide: Boolean get() = Vector3f(along).cross(UP).dot(normal) > 0f
    val yaw: Float get() = MotionMath.yawOfDirection(along)

    private companion object {
        val UP = Vector3f(0f, 1f, 0f)
    }
}

/** Pure over [ScenePhysicsQueries], so a fake world tests it. */
object SideWallRunPlanner {

    sealed interface Step {
        class Run(val feet: Vector3f) : Step
        class End(val feet: Vector3f, val velocity: Vector3f) : Step
    }

    /** A wall beside the body, near parallel to [forward], at [speed] fast enough: the run along it. */
    fun find(
        feet: Vector3f, forward: Vector3f, speed: Float, t: SideWallRunTuning, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): SideRun? {
        if (!t.enabled || speed < t.minSpeed) return null
        val dir = Vector3f(forward).setComponent(1, 0f)
        if (dir.lengthSquared() < 1e-8f) return null
        dir.normalize()
        val right = LedgePlanner.rightOf(dir)
        for (side in floatArrayOf(1f, -1f)) {
            val normal = wallNormal(feet, Vector3f(right).mul(side), t.reach, queries, layerMask, exclude) ?: continue
            if (abs(normal.dot(dir)) > MAX_FACING) continue
            val along = Vector3f(dir).fma(-dir.dot(normal), normal).normalize()
            return SideRun(normal, along, speed, t.lift)
        }
        return null
    }

    /** Ends at [SideWallRunTuning.maxTime], where the wall ends, on the ground, on crouch (falls) or jump (kicks off). */
    @Suppress("LongParameterList")
    fun advance(
        run: SideRun, feet: Vector3f, time: Float, jump: Boolean, drop: Boolean, t: SideWallRunTuning, dt: Float,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Step {
        val velocity = Vector3f(run.along).mul(run.speed).add(0f, run.rise, 0f)
        if (jump) return Step.End(Vector3f(feet), Vector3f(run.along).mul(run.speed).fma(t.kickOut, run.normal).add(0f, t.kickUp, 0f))
        if (drop || time >= t.maxTime) return Step.End(Vector3f(feet), velocity.fma(1f, run.normal))
        run.rise -= t.gravity * dt
        val next = Vector3f(feet).fma(dt, Vector3f(run.along).mul(run.speed).add(0f, run.rise, 0f))
        if (wallNormal(next, Vector3f(run.normal).negate(), t.reach, queries, layerMask, exclude) == null) return Step.End(Vector3f(feet), velocity)
        if (run.rise < 0f) {
            val ground = ClimbPlanner.groundUnder(feet, feet.y - next.y + GROUND_REACH, queries, layerMask, exclude)
            if (ground != null) return Step.End(Vector3f(feet.x, ground.y, feet.z), Vector3f(run.along).mul(run.speed))
        }
        return Step.Run(next)
    }

    private fun wallNormal(feet: Vector3f, toward: Vector3f, reach: Float, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): Vector3f? {
        val from = Vector3f(feet).add(0f, PROBE_HEIGHT, 0f)
        val hit = queries.raycast(from, Vector3f(from).fma(reach, toward), layerMask, exclude) ?: return null
        if (abs(hit.normal.y) >= WALL_MAX_UP) return null
        return Vector3f(hit.normal).setComponent(1, 0f).normalize()
    }

    /** Above the feet: the hips. */
    private const val PROBE_HEIGHT = 1f
    /** |cos| between the wall's normal and the run: above this the wall is ahead, not beside. */
    private const val MAX_FACING = 0.5f
    private const val WALL_MAX_UP = 0.3f
    private const val GROUND_REACH = 0.05f
}
