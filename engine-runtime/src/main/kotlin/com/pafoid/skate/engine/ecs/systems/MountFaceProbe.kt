package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MountGround
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector3f

/**
 * The face of a ramp that is too steep to look for straight down, up to vertical: it is measured across, from the
 * middle of the round end ([ball] metres) of the rider's upright body. The distance it gives is [hover] when that end
 * is as far from the face as he rides, which keeps the body clear of it.
 */
internal class MountFaceProbe(
    private val queries: GroundQueries,
    private val config: GroundConfig,
    private val mask: Int,
    private val body: IPhysicsBody3D,
    private val ball: Float,
    private val hover: Float,
) {
    /** The face he rides on, which was [last] steep; null past its end, and where it is not steep any more. */
    fun along(feet: Vector3f, last: Vector3f): MountGround? =
        if (last.y > LEVEL_Y) null else fit(Vector3f(feet).add(0f, ball, 0f), last, WHILE_RIDING)

    /** The face he falls onto; null for an edge. */
    fun below(feet: Vector3f): MountGround? {
        val from = Vector3f(feet).add(0f, ball + RAISED, 0f)
        val to = Vector3f(feet).add(0f, ball - FALL_REACH, 0f)
        val face = queries.sphereCast(ball, from, to, mask, body)
            ?.takeIf { it.fraction > 0f && it.normal.y in FLATTEST_Y..STEEP_Y }?.normal ?: return null
        return fit(Vector3f(feet).add(0f, ball, 0f), face, WHEN_FALLING)
    }

    private fun fit(middle: Vector3f, last: Vector3f, mostBent: Float): MountGround? {
        val up = Vector3f(WORLD_UP).fma(-last.y, last).normalize()
        val lower = touch(Vector3f(middle).fma(-LOWER, up), last, mostBent)
        val flattest = if (lower == null) STEEP_Y else lower.normal.y + EDGE
        val under = touch(middle, last, mostBent)?.takeIf { it.normal.y <= flattest } ?: return null
        val travel = Vector3f(CharacterBodies.velocity(body)).let { it.fma(-it.dot(last), last) }
        if (travel.length() < MIN_TRAVEL_SPEED) travel.set(up)
        travel.normalize()
        val front = touch(Vector3f(middle).fma(AXLE, travel), last, mostBent)
        val rear = touch(Vector3f(middle).fma(-AXLE, travel), last, mostBent)
        val normal = Vector3f(under.normal)
        if (front != null && rear != null) {
            val line = Vector3f(front.point).sub(rear.point).normalize()
            normal.fma(-normal.dot(line), line).normalize()
        }
        if (normal.y < FLATTEST_Y) upright(normal)
        val sag = if (front != null && rear != null) {
            Vector3f(front.point).lerp(rear.point, 0.5f).sub(under.point).dot(normal).coerceAtLeast(0f)
        } else {
            0f
        }
        val across = Vector3f(middle).sub(under.point).dot(normal)
        val distance = hover + across - ridingHeight(normal)
        val grounded = distance <= config.groundedDistance
        val slope = GroundMath.slopeDegrees(normal)
        val info = GroundInfo(true, distance, normal, slope, grounded, walkable = true, steep = true)
        return MountGround(info, across - sag - ball * normal.y, under.gameObject).takeIf { normal.y < STEEP_Y }
    }

    /** As on a slope that is not steep, but never so near that the body touches the face. */
    private fun ridingHeight(normal: Vector3f): Float =
        maxOf(config.sampleRadius + (hover + ball - config.sampleRadius) * normal.y, ball + CLEAR)

    /** A vertical face has no way up for a heading; almost vertical it has. */
    private fun upright(normal: Vector3f) {
        normal.y = 0f
        normal.normalize().setComponent(1, FLATTEST_Y).normalize()
    }

    /** Swept as a small sphere: a ray of Bullet's stops up to 3 cm before a hull and turns its normal by 20 degrees. */
    private fun touch(from: Vector3f, normal: Vector3f, mostBent: Float): PhysicsHit? {
        val start = Vector3f(from).fma(RAISED, normal)
        val end = Vector3f(from).fma(-(ball + REACH), normal)
        return queries.sphereCast(TIP, start, end, mask, body)
            ?.takeIf { it.fraction > 0f && it.normal.dot(normal) >= mostBent && it.normal.y >= OVERHANG_Y }
            ?.let { it.copy(point = Vector3f(start).lerp(end, it.fraction).fma(-TIP, it.normal)) }
    }

    companion object {
        /** cos 37 degrees: from here on his front axle can be where a look straight down finds nothing to stand on. */
        const val STEEP_Y = 0.7986f

        /** cos 18 degrees: no single bend leads from here onto a steep face. */
        private const val LEVEL_Y = 0.951f

        /** cos 87 degrees. */
        private const val FLATTEST_Y = 0.0523f
        private const val OVERHANG_Y = -0.05f

        /** cos 35 and cos 20 degrees: a sharper bend is another face, or the edge of one. */
        private const val WHILE_RIDING = 0.819f
        private const val WHEN_FALLING = 0.94f

        /** Metres from the body to the face: more than a step of the physics cuts off a bend at 8 m/s. */
        private const val CLEAR = 0.05f
        private const val AXLE = 0.23f
        private const val TIP = 0.05f

        /** Metres down the face to look if the small sphere already rolls over the lip: its normal is flatter there. */
        private const val LOWER = 0.1f
        private const val EDGE = 0.02f
        private const val RAISED = 0.1f
        private const val REACH = 0.45f
        private const val FALL_REACH = 0.6f
        private const val MIN_TRAVEL_SPEED = 0.1f
    }
}
