package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.PhysicsHit
import kotlinx.serialization.Serializable
import org.joml.Quaternionf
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
class SideRun(val normal: Vector3f, val along: Vector3f, var speed: Float, val tuning: SideWallRunTuning) {
    var rise = tuning.lift

    /** Half the runner's width, height and depth: the run ends where this does not fit. */
    val body = Vector3f(0.25f, 0.85f, 0.25f)
    var time = 0f

    var obstacle: GameObject? = null
        internal set

    /** Where the wall was met, hip high. */
    val face = Vector3f()

    /** The wall is on the character's left. */
    val leftSide: Boolean get() = Vector3f(along).cross(UP).dot(normal) > 0f
    val yaw: Float get() = MotionMath.yawOfDirection(along)

    private companion object {
        val UP = Vector3f(0f, 1f, 0f)
    }
}

/** Pure over [Probe], so a fake world tests it. */
object SideWallRunPlanner {

    sealed interface Step {
        class Run(val feet: Vector3f) : Step
        class End(val feet: Vector3f, val velocity: Vector3f) : Step
    }

    /** A wall beside the body, near parallel to [forward], at [speed] fast enough: the run along it. */
    fun find(feet: Vector3f, forward: Vector3f, speed: Float, t: SideWallRunTuning, probe: Probe): SideRun? {
        val dir = Vector3f(forward).setComponent(1, 0f)
        if (!t.enabled || speed < t.minSpeed || dir.lengthSquared() < 1e-8f) return null
        dir.normalize()
        val right = LedgePlanner.rightOf(dir)
        return SIDES.asSequence().mapNotNull { wallAt(feet, Vector3f(right).mul(it), t.reach, probe) }
            .map { it to Vector3f(it.normal).setComponent(1, 0f).normalize() }
            .firstOrNull { (_, normal) -> abs(normal.dot(dir)) <= MAX_FACING }
            ?.let { (wall, normal) ->
                SideRun(normal, Vector3f(dir).fma(-dir.dot(normal), normal).normalize(), speed, t).also {
                    it.obstacle = wall.gameObject
                    it.face.set(wall.point)
                }
            }
    }

    /**
     * Ends at the run's max time, where the wall ends or something is in the way, on the ground, on crouch (falls) or
     * jump (kicks off).
     */
    fun advance(run: SideRun, feet: Vector3f, input: TraversalInput, dt: Float, probe: Probe): Step {
        val t = run.tuning
        run.time += dt
        val running = Vector3f(run.along).mul(run.speed)
        return when {
            input.jumpPressed -> Step.End(Vector3f(feet), running.fma(t.kickOut, run.normal).add(0f, t.kickUp, 0f))
            input.dropPressed || run.time >= t.maxTime ->
                Step.End(Vector3f(feet), running.add(0f, run.rise, 0f).add(run.normal))
            else -> glide(run, feet, dt, probe)
        }
    }

    private fun glide(run: SideRun, feet: Vector3f, dt: Float, probe: Probe): Step {
        val velocity = Vector3f(run.along).mul(run.speed).add(0f, run.rise, 0f)
        run.rise -= run.tuning.gravity * dt
        val next = Vector3f(feet).fma(dt, Vector3f(run.along).mul(run.speed).add(0f, run.rise, 0f))
        val ground = if (run.rise < 0f) {
            val below = feet.y - next.y + GROUND_REACH
            ClimbPlanner.groundUnder(feet, below, probe.queries, probe.layerMask, probe.exclude)
        } else {
            null
        }
        val wall = wallAt(next, Vector3f(run.normal).negate(), run.tuning.reach, probe)
        return when {
            wall == null -> Step.End(Vector3f(feet), velocity)
            ground != null -> Step.End(Vector3f(feet.x, ground.y, feet.z), Vector3f(run.along).mul(run.speed))
            blocked(run, next, wall, probe) -> Step.End(Vector3f(feet), velocity)
            else -> Step.Run(next)
        }
    }

    /** The body's side is kept clear of [wall] itself, which may be one object with what is ahead. */
    private fun blocked(run: SideRun, feet: Vector3f, wall: PhysicsHit, probe: Probe): Boolean {
        val gap = Vector3f(feet).sub(wall.point).dot(run.normal)
        val half = Vector3f(run.body)
        half.x = minOf(half.x, gap - WALL_CLEARANCE).coerceAtLeast(WALL_CLEARANCE)
        val center = Vector3f(feet).add(0f, half.y + VaultTuning.CHECK_LIFT, 0f)
        val rotation = Quaternionf().rotateY(run.yaw)
        val shape = ColliderShape.Box(half)
        return probe.queries.overlap(shape, center, rotation, probe.layerMask, probe.exclude).isNotEmpty()
    }

    private fun wallAt(feet: Vector3f, toward: Vector3f, reach: Float, probe: Probe): PhysicsHit? {
        val from = Vector3f(feet).add(0f, PROBE_HEIGHT, 0f)
        return probe.ray(from, Vector3f(from).fma(reach, toward))?.takeIf { abs(it.normal.y) < WALL_MAX_UP }
    }

    private val SIDES = listOf(1f, -1f)

    /** Above the feet: the hips. */
    private const val PROBE_HEIGHT = 1f

    /** |cos| between the wall's normal and the run: above this the wall is ahead, not beside. */
    private const val MAX_FACING = 0.5f
    private const val WALL_MAX_UP = 0.3f
    private const val GROUND_REACH = 0.05f
    private const val WALL_CLEARANCE = 0.05f
}
