package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import org.joml.Vector3f

enum class MountRequest { NONE, MOUNT, DISMOUNT }

/** Carried (kinematic, collides with nothing) while ridden, a free body otherwise. */
data class MountBodyState(val kinematic: Boolean, val collisionMask: Int)

/**
 * What a mount does when it gets rid of its rider: [velocity] in m/s and [spin] in rad/s, in world space. On the flat
 * it stops within [rollsAtMost] metres.
 */
class MountLaunch(
    val velocity: Vector3f, val spin: Vector3f = Vector3f(), val rollsAtMost: Float = Float.POSITIVE_INFINITY,
) {
    /** Share of its speed that it loses per second. */
    val slowing: Float get() = MotionMath.flatLength(velocity) / rollsAtMost.coerceAtLeast(MIN_ROLL)

    private companion object {
        const val MIN_ROLL = 0.1f
    }
}

data class CameraPreset(val distance: Float, val height: Float)

object MountMath {

    /** Hover speed per meter of height error, and its cap. */
    private const val HOVER_GAIN = 12f
    private const val HOVER_MAX_SPEED = 2f

    /** Extra height above the ride height past which the rider counts as airborne (ollie) and is not held. */
    const val HOVER_AIRBORNE_MARGIN = 0.03f

    /** Null when airborne or no surface is below. [distance] is feet to surface. */
    fun hoverVelocity(found: Boolean, distance: Float, rideHeight: Float): Float? {
        if (!found || distance > rideHeight + HOVER_AIRBORNE_MARGIN) return null
        return ((rideHeight - distance) * HOVER_GAIN).coerceIn(-HOVER_MAX_SPEED, HOVER_MAX_SPEED)
    }

    /** Characters never collide with it, so they can walk through and over their mount. */
    const val MOUNT_LAYER = 2

    fun mountMask(mounted: Boolean): Int = if (mounted) 0 else -1

    fun characterMask(current: Int): Int = current and MOUNT_LAYER.inv()

    fun mountBodyState(mounted: Boolean) = MountBodyState(kinematic = mounted, collisionMask = mountMask(mounted))

    /** [yaw] 0 = +Z. */
    fun mountPosition(feet: Vector3f, yaw: Float, offset: Vector3f, dest: Vector3f = Vector3f()): Vector3f =
        dest.set(offset).rotateY(yaw).add(feet)

    fun riderFeet(mountPosition: Vector3f, mountYaw: Float, offset: Vector3f, dest: Vector3f = Vector3f()): Vector3f =
        dest.set(offset).rotateY(mountYaw).negate().add(mountPosition)

    /** Mounted, the feet are held [rideHeight] above the surface (on the deck), so the grounded band rises by that much. */
    fun grounded(ground: GroundInfo, mounted: Boolean, rideHeight: Float, groundedDistance: Float): Boolean {
        if (!mounted) return ground.standing
        return ground.found && ground.walkable && ground.distance <= rideHeight + groundedDistance
    }

    /** NaN (no target in the scene) never can. */
    fun inRange(distance: Float, range: Float): Boolean = !distance.isNaN() && distance <= range

    /** Not on a press of the shared button ([togglePressed], gamepad Y) that gets on a mount in range. */
    fun recall(pressed: Boolean, mounted: Boolean, carried: Boolean, togglePressed: Boolean, distance: Float, range: Float): Boolean =
        pressed && !mounted && !carried && !(togglePressed && inRange(distance, range))

    fun toggle(mounted: Boolean, pressed: Boolean, distance: Float, range: Float): MountRequest = when {
        !pressed -> MountRequest.NONE
        mounted -> MountRequest.DISMOUNT
        inRange(distance, range) -> MountRequest.MOUNT
        else -> MountRequest.NONE
    }
}
