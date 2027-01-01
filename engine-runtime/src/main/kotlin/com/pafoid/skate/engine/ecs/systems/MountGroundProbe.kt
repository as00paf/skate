package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.MountGround
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Vector3f
import kotlin.math.abs

/**
 * The ground a mount rolls on, swept as spheres under its middle, its axles along the travel and its sides: the slope
 * between those follows a curve and rolls over a small edge.
 */
internal class MountGroundProbe(
    private val queries: GroundQueries,
    private val config: GroundConfig,
    private val mask: Int,
    private val body: IPhysicsBody3D,
) {
    private val radius = maxOf(config.sampleRadius, MIN_RADIUS)
    private val reach = config.probeStartHeight + config.snapDistance

    /**
     * Ground steeper than a walker stands on counts only as the way he already rides goes on up it, or when he falls
     * onto it. His body is round below, with the radius [ball]. Null over a gap, an edge or the side of a ledge.
     */
    fun probe(feet: Vector3f, rider: MountRiderComponent, ball: Float): MountGround? {
        val face = MountFaceProbe(queries, config, mask, body, ball, rider.hoverHeight)
        val ridden = rider.surface.takeIf { it.following }?.normal
        val onFace = ridden?.takeIf { it.y < MountFaceProbe.STEEP_Y }?.let { face.along(feet, it) }
        val level = if (onFace == null) level(feet) else null
        return onFace
            ?: level?.takeIf { it.info.walkable }
            ?: (if (ridden != null) face.along(feet, ridden) else face.below(feet))
            ?: level
    }

    private fun level(feet: Vector3f): MountGround? = wheel(feet)?.let { rolled(feet, it) } ?: wall(feet)

    private fun rolled(feet: Vector3f, under: GroundInfo): MountGround {
        val travel = CharacterBodies.velocity(body).apply { y = 0f }
        if (travel.length() < MIN_TRAVEL_SPEED) {
            travel.set(0f, 0f, 1f).rotateY(MotionMath.yawOfRotation(body.getRotation()))
        }
        travel.normalize()
        val side = Vector3f(travel.z, 0f, -travel.x)
        val front = wheel(Vector3f(travel).mul(AXLE).add(feet))
        val rear = wheel(Vector3f(travel).mul(-AXLE).add(feet))
        val left = roll(Vector3f(side).mul(config.sampleRadius).add(feet))
        val right = roll(Vector3f(side).mul(-config.sampleRadius).add(feet))
        val normal = Vector3f(under.normal)
        var sag = 0f
        if (front != null && rear != null) {
            sag = (under.distance - (front.distance + rear.distance) / 2f).coerceAtLeast(0f)
            val plane = left != null && right != null &&
                abs((left.distance + right.distance) / 2f - under.distance) < PLANE_TOLERANCE
            val roll = if (plane) slope(left, right, config.sampleRadius) else 0f
            normal.set(travel).mul(-slope(front, rear, AXLE)).add(side.mul(-roll)).add(0f, 1f, 0f).normalize()
        }
        val slope = GroundMath.slopeDegrees(normal)
        val walkable = GroundMath.isWalkable(slope, config.maxSlopeDeg)
        return MountGround(under.copy(normal = normal, slopeDeg = slope, walkable = walkable), radius, sag)
    }

    /** Metres up per metre from [behind] to [ahead], each [offset] from the middle. */
    private fun slope(ahead: GroundInfo?, behind: GroundInfo?, offset: Float): Float =
        if (ahead == null || behind == null) 0f else (behind.distance - ahead.distance) / (2f * offset)

    /**
     * Past an edge the sphere still hangs on it, steeper than any slope: the wheel is then over the ground below, or
     * over nothing.
     */
    private fun wheel(feet: Vector3f): GroundInfo? =
        below(feet)?.let { below -> roll(feet) ?: below.takeIf { it.walkable } }

    /** A face too steep to ride straight under the feet, where samples around them would start inside it. */
    private fun wall(feet: Vector3f): MountGround? =
        below(feet)?.takeIf { !it.walkable }?.let { MountGround(it, footRadius = 0f, sag = 0f) }

    private fun below(feet: Vector3f): GroundInfo? {
        val top = Vector3f(feet).add(0f, config.probeStartHeight, 0f)
        val bottom = Vector3f(feet).sub(0f, config.snapDistance, 0f)
        return queries.raycast(top, bottom, mask, body)?.let { ground(it.fraction, it.normal) }
    }

    private fun roll(feet: Vector3f): GroundInfo? {
        val top = Vector3f(feet).add(0f, config.probeStartHeight + radius, 0f)
        val bottom = Vector3f(feet).add(0f, radius - config.snapDistance, 0f)
        return queries.sphereCast(radius, top, bottom, mask, body)
            ?.takeIf { it.fraction > 0f }?.let { ground(it.fraction, it.normal) }?.takeIf { it.walkable }
    }

    private fun ground(fraction: Float, normal: Vector3f): GroundInfo {
        val slope = GroundMath.slopeDegrees(normal)
        val distance = fraction * reach - config.probeStartHeight
        val walkable = GroundMath.isWalkable(slope, config.maxSlopeDeg)
        return GroundInfo(true, distance, Vector3f(normal), slope, distance <= config.groundedDistance, walkable)
    }

    private companion object {
        const val MIN_RADIUS = 0.05f
        const val MIN_TRAVEL_SPEED = 0.1f

        /** Metres from a mount's middle to each axle. */
        const val AXLE = 0.23f

        /** Metres the middle may lie off the line between both sides: more is an edge or a rail, not a slope. */
        const val PLANE_TOLERANCE = 0.02f
    }
}
