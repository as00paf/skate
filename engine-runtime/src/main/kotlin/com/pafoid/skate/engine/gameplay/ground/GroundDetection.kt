package com.pafoid.skate.engine.gameplay.ground

import com.pafoid.skate.engine.utils.WORLD_UP
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.sqrt

@Serializable
data class GroundConfig(
    val footOffset: Float = 0f,
    /** Rays start this far above the feet so slightly sunken feet still find the ground. */
    val probeStartHeight: Float = 0.1f,
    val groundedDistance: Float = 0.05f,
    val snapDistance: Float = 0.3f,
    /** Radius of the three extra rays that estimate the surface normal. */
    val sampleRadius: Float = 0.15f,
    /** Steeper surfaces count as airborne. */
    val maxSlopeDeg: Float = 50f,
    val stepHeight: Float = 0.3f,
    val stepProbeDistance: Float = 0.4f,
    /** m/s, for snapping down and stepping up. */
    val maxSnapSpeed: Float = 6f,
    val snapToGround: Boolean = true,
    val stepUp: Boolean = true,
)

data class GroundInfo(
    val found: Boolean = false,
    /** Negative when the feet are below the surface. */
    val distance: Float = Float.MAX_VALUE,
    val normal: Vector3f = Vector3f(WORLD_UP),
    val slopeDeg: Float = 0f,
    val grounded: Boolean = false,
    val walkable: Boolean = true,
) {
    val standing: Boolean get() = grounded && walkable
}

/** Hit fraction 0..1 along the ray, or null. */
fun interface RayCaster {
    fun cast(from: Vector3f, to: Vector3f): Float?
}

object GroundMath {

    /** Null when the points are degenerate. */
    fun normalFromPoints(a: Vector3f, b: Vector3f, c: Vector3f): Vector3f? {
        val n = Vector3f(b).sub(a).cross(Vector3f(c).sub(a))
        val len = n.length()
        if (len.isNaN() || len < 1e-6f) return null
        n.div(len)
        if (n.y < 0f) n.negate()
        return n
    }

    fun slopeDegrees(normal: Vector3f): Float =
        Math.toDegrees(acos(normal.y.coerceIn(-1f, 1f)).toDouble()).toFloat()

    /** Keeps horizontal motion ([vx], [vz]) parallel to the surface. */
    fun verticalOnSlope(vx: Float, vz: Float, normal: Vector3f): Float {
        if (normal.y < 1e-3f) return 0f
        return -(normal.x * vx + normal.z * vz) / normal.y
    }

    /** How far a round foot of [radius] resting on the slope holds its lowest point above the surface under it. */
    fun footLift(normal: Vector3f, radius: Float): Float =
        if (normal.y < 1e-3f) 0f else radius * (1f / normal.y - 1f)

    fun snapVelocity(gap: Float, dt: Float, maxSpeed: Float): Float {
        if (gap <= 0f || dt <= 0f) return 0f
        return -min(gap / dt, maxSpeed)
    }

    fun stepVelocity(height: Float, dt: Float, maxSpeed: Float): Float {
        if (height <= 0f || dt <= 0f) return 0f
        return min(height / dt, maxSpeed)
    }

    fun horizontalLength(x: Float, z: Float) = sqrt(x * x + z * z)

    fun isWalkable(slopeDeg: Float, maxSlopeDeg: Float) = abs(slopeDeg) <= maxSlopeDeg
}

/** Only uses [RayCaster], so it is testable without physics. */
class GroundDetector(private val config: GroundConfig, private val caster: RayCaster) {

    fun probe(feet: Vector3f): GroundInfo {
        val center = castDown(feet.x, feet.y, feet.z) ?: return GroundInfo()

        val r = config.sampleRadius
        var normal = Vector3f(WORLD_UP)
        if (r > 0f) {
            val offsets = listOf(0f to r, -r * 0.866f to -r * 0.5f, r * 0.866f to -r * 0.5f)
            val points = offsets.mapNotNull { (dx, dz) ->
                castDown(feet.x + dx, feet.y, feet.z + dz)?.let { Vector3f(feet.x + dx, -it, feet.z + dz) }
            }
            if (points.size == offsets.size) {
                GroundMath.normalFromPoints(points[0], points[1], points[2])?.let { normal = it }
            }
        }

        val slope = GroundMath.slopeDegrees(normal)
        return GroundInfo(
            found = true,
            distance = center,
            normal = normal,
            slopeDeg = slope,
            grounded = center <= config.groundedDistance + GroundMath.footLift(normal, r),
            walkable = GroundMath.isWalkable(slope, config.maxSlopeDeg),
        )
    }

    /** Null when there is no climbable step ahead; a step's face is upright, a ramp is not a step. */
    fun findStep(feet: Vector3f, dirX: Float, dirZ: Float): Float? {
        val len = GroundMath.horizontalLength(dirX, dirZ)
        if (len < 1e-4f) return null
        val d = config.stepProbeDistance
        val fx = dirX / len * d
        val fz = dirZ / len * d

        val face = cast(feet.x, feet.y + LOW_RAY, feet.z, fx, 0f, fz) ?: return null
        if (cast(feet.x, feet.y + config.stepHeight, feet.z, fx, 0f, fz) != null) return null

        val height = heightAt(feet, fx, fz) ?: return null
        val before = (face - FACE_RUN / d).coerceAtLeast(0f)
        val foot = heightAt(feet, fx * before, fz * before) ?: 0f
        val faceDeg = Math.toDegrees(atan2(LOW_RAY - foot, FACE_RUN).toDouble()).toFloat()
        if (faceDeg < MIN_STEP_FACE_DEG) return null
        return if (height > MIN_STEP) height else null
    }

    /** Surface above the feet at an offset from them, up to the step height. */
    private fun heightAt(feet: Vector3f, dx: Float, dz: Float): Float? {
        val x = feet.x + dx
        val z = feet.z + dz
        val fraction = caster.cast(Vector3f(x, feet.y + config.stepHeight, z), Vector3f(x, feet.y, z)) ?: return null
        return config.stepHeight * (1f - fraction)
    }

    private fun cast(x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float): Float? =
        caster.cast(Vector3f(x, y, z), Vector3f(x + dx, y + dy, z + dz))

    private fun castDown(x: Float, feetY: Float, z: Float): Float? {
        val total = config.probeStartHeight + config.snapDistance
        val fraction = caster.cast(
            Vector3f(x, feetY + config.probeStartHeight, z),
            Vector3f(x, feetY - config.snapDistance, z),
        ) ?: return null
        return fraction * total - config.probeStartHeight
    }

    private companion object {
        const val LOW_RAY = 0.05f
        const val MIN_STEP = 0.01f
        const val MIN_STEP_FACE_DEG = 65f
        const val FACE_RUN = 0.01f
    }
}

object GroundMotion {

    private const val RISING = 0.1f

    /** Null leaves physics alone (airborne, jumping or no ground). */
    fun verticalVelocity(
        config: GroundConfig,
        ground: GroundInfo,
        step: Float?,
        wasGrounded: Boolean,
        currentVy: Float,
        horizontalX: Float,
        horizontalZ: Float,
        jumping: Boolean,
        dt: Float,
    ): Float? {
        val along = if (ground.standing) GroundMath.verticalOnSlope(horizontalX, horizontalZ, ground.normal) else 0f
        if (jumping || currentVy > RISING + maxOf(along, 0f)) return null

        if (config.stepUp && step != null && ground.standing) {
            return GroundMath.stepVelocity(step, dt, config.maxSnapSpeed)
        }
        if (ground.standing) {
            val moving = GroundMath.horizontalLength(horizontalX, horizontalZ) > 1e-3f
            return if (moving) along else null
        }
        if (config.snapToGround && wasGrounded && ground.found && ground.walkable && ground.distance > 0f) {
            return GroundMath.snapVelocity(ground.distance, dt, config.maxSnapSpeed)
        }
        return null
    }
}
