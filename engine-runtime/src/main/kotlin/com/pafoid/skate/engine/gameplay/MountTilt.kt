package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.exp

/** The ground under a mount. [feetHeight] is from the feet to the line the axles stand on, along its normal (m). */
class MountGround(val info: GroundInfo, val feetHeight: Float, val on: GameObject? = null) {

    /**
     * [info]'s distance is that of a round foot of [footRadius] (0: straight down); the ground dips [sag] metres below
     * the line between both axles.
     */
    constructor(info: GroundInfo, footRadius: Float, sag: Float) :
        this(info, footRadius - (footRadius - info.distance + sag) * info.normal.y)
}

/**
 * Lays a ridden mount on the slope under it. On the ground it turns no faster than [MAX_TURN], which rounds off an edge
 * but keeps up with a curved ramp; in the air it eases back to level. It advances with the physics steps, and is drawn
 * between the last two like the rider.
 */
class MountTilt {

    /** The mount's up axis (unit). */
    val normal = Vector3f(WORLD_UP)
    private val previousNormal = Vector3f(WORLD_UP)

    /** How much farther than the hover height the rider's feet are from the surface now, along [normal] (m). */
    private var gap = 0f
    private var previousGap = 0f

    /**
     * One physics step over [ground]. A mount that no longer [rides] still leans on ground at least as steep as itself,
     * the wall of a quarter pipe; flatter ground is what it flies over or off.
     */
    fun step(ground: MountGround?, rides: Boolean, hoverHeight: Float, dt: Float) {
        previousNormal.set(normal)
        previousGap = gap
        val touched = ground?.takeIf { rides || leansOn(it.info, hoverHeight) }
        if (touched != null) {
            turnTo(touched.info.normal, MAX_TURN * dt)
        } else {
            turnTo(WORLD_UP, angleTo(WORLD_UP) * (1f - exp(-LEVEL_RATE * dt)))
        }
        val widest = if (touched?.info?.steep == true) MAX_STEEP_GAP else MAX_GAP
        val target = touched?.let { (it.feetHeight - hoverHeight).coerceIn(-widest, widest) } ?: 0f
        gap = MotionMath.approach(gap, target, GAP_SPEED * dt)
    }

    private fun leansOn(wall: GroundInfo, hoverHeight: Float): Boolean {
        if (wall.steep) return wall.normal.y <= normal.y && wall.distance <= hoverHeight + STEEP_REACH
        val near = hoverHeight + WALL_REACH + GroundMath.footLift(wall.normal, WALL_REACH)
        return wall.normal.y in STEEPEST_Y..normal.y && wall.distance <= near
    }

    /**
     * Pose of a mount [offset] from the rider's [feet] on the flat (heading frame, [yaw] 0 = +Z), its underside on the
     * surface, at [alpha] (0 to 1) between the last two steps.
     */
    fun pose(feet: Vector3f, yaw: Float, offset: Vector3f, hoverHeight: Float, alpha: Float = 1f): MountPose {
        val up = Vector3f(previousNormal).lerp(normal, alpha).normalize()
        val forward = Vector3f(0f, 0f, 1f).rotateY(yaw)
        forward.y = -(up.x * forward.x + up.z * forward.z) / up.y
        forward.normalize()
        val rotation = Quaternionf().setFromNormalized(Matrix3f(Vector3f(up).cross(forward), up, forward))
        val height = hoverHeight + previousGap + (gap - previousGap) * alpha
        val position = rotation.transform(Vector3f(offset).add(0f, hoverHeight, 0f)).add(feet).sub(up.mul(height))
        return MountPose(position, rotation)
    }

    fun level() {
        normal.set(WORLD_UP)
        previousNormal.set(WORLD_UP)
        gap = 0f
        previousGap = 0f
    }

    private fun angleTo(target: Vector3fc): Float = acos(normal.dot(target).coerceIn(-1f, 1f))

    private fun turnTo(target: Vector3fc, maxAngle: Float) {
        val angle = angleTo(target)
        if (angle <= maxAngle || angle < SAME_ANGLE) {
            normal.set(target)
            return
        }
        val axis = Vector3f(normal).cross(target).normalize()
        normal.rotateAxis(maxAngle, axis.x, axis.y, axis.z).normalize()
    }

    private companion object {
        /** Radians per second. */
        const val MAX_TURN = 2.5f * PI.toFloat()

        /** Per second. */
        const val LEVEL_RATE = 5f

        /** cos 80 degrees. */
        const val STEEPEST_Y = 0.17f
        const val WALL_REACH = 0.15f
        const val MAX_GAP = 0.05f

        /** An upright body keeps its feet this much farther from a face that is almost vertical. */
        const val MAX_STEEP_GAP = 0.15f

        /** Metres from a face below him at which the board turns to it. */
        const val STEEP_REACH = 0.35f
        const val GAP_SPEED = 1f
        const val SAME_ANGLE = 1e-4f
    }
}

class MountPose(val position: Vector3f, val rotation: Quaternionf)
