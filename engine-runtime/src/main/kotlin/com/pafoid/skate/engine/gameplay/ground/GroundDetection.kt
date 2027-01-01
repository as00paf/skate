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
    fun findStep(feet: Vector3f, dirX: Float, dirZ: Float): StepAhead? {
        val len = GroundMath.horizontalLength(dirX, dirZ)
        if (len < 1e-4f) return null
        val ahead = Vector3f(dirX, 0f, dirZ).mul(config.stepProbeDistance / len)
        return castFrom(feet, LOW_RAY, ahead)?.let { stepBehind(feet, ahead, it) }
    }

    /** [face] is the share of [ahead] where something stands in the way of the feet. */
    private fun stepBehind(feet: Vector3f, ahead: Vector3f, face: Float): StepAhead? {
        val onTop = Vector3f(ahead).mul(face + config.sampleRadius / config.stepProbeDistance)
        val height = if (castFrom(feet, config.stepHeight, onTop) == null) heightAt(feet, onTop) else null
        return height?.takeIf { it > MIN_STEP && isUpright(feet, ahead, face) }
            ?.let { StepAhead(it, face * config.stepProbeDistance) }
    }

    /**
     * A surface over the low ray just before the face is the grazed edge of a step, or a ramp that Bullet's collision
     * margin raises. The ramp is still there further back.
     */
    private fun isUpright(feet: Vector3f, ahead: Vector3f, face: Float): Boolean {
        val near = heightBefore(feet, ahead, face, FACE_RUN)
        if (near <= LOW_RAY) return isSteep(LOW_RAY - near, FACE_RUN)
        return isSteep(near - heightBefore(feet, ahead, face, GRAZE_RUN), GRAZE_RUN - FACE_RUN)
    }

    private fun isSteep(rise: Float, run: Float) = Math.toDegrees(atan2(rise, run).toDouble()) >= MIN_STEP_FACE_DEG

    private fun heightBefore(feet: Vector3f, ahead: Vector3f, face: Float, metres: Float): Float {
        val before = (face - metres / config.stepProbeDistance).coerceAtLeast(0f)
        return heightAt(feet, Vector3f(ahead).mul(before)) ?: 0f
    }

    /** Surface above the feet at a horizontal [offset] from them, up to the step height. */
    private fun heightAt(feet: Vector3f, offset: Vector3f): Float? {
        val foot = Vector3f(feet).add(offset)
        return caster.cast(Vector3f(foot).add(0f, config.stepHeight, 0f), foot)?.let { config.stepHeight * (1f - it) }
    }

    private fun castFrom(feet: Vector3f, height: Float, along: Vector3f): Float? {
        val from = Vector3f(feet).add(0f, height, 0f)
        return caster.cast(from, Vector3f(from).add(along))
    }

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
        const val MIN_STEP_FACE_DEG = 65.0
        const val FACE_RUN = 0.01f

        /** Metres before a face where its edge is no longer grazed: Bullet's rays hit a box up to 3 cm early. */
        const val GRAZE_RUN = 0.05f
    }
}

object GroundMotion {

    private const val RISING = 0.1f

    /** A body rising faster than this is leaving the ground, not following it. */
    fun risingLimit(ground: GroundInfo, velocity: Vector3f): Float = RISING + maxOf(slopeSpeed(ground, velocity), 0f)

    private fun slopeSpeed(ground: GroundInfo, velocity: Vector3f): Float =
        if (ground.standing) GroundMath.verticalOnSlope(velocity.x, velocity.z, ground.normal) else 0f

    /** Null leaves physics alone (airborne, rising or no ground). */
    fun verticalVelocity(
        config: GroundConfig,
        ground: GroundInfo,
        wasGrounded: Boolean,
        velocity: Vector3f,
        dt: Float,
    ): Float? {
        val snaps = config.snapToGround && wasGrounded && ground.found && ground.walkable && ground.distance > 0f
        val moving = GroundMath.horizontalLength(velocity.x, velocity.z) > 1e-3f
        return when {
            velocity.y > risingLimit(ground, velocity) -> null
            ground.standing -> if (moving) slopeSpeed(ground, velocity) else null
            snaps -> GroundMath.snapVelocity(ground.distance, dt, config.maxSnapSpeed)
            else -> null
        }
    }
}
