package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Carries a mounted rider along the ground at the speed *along the surface* it is given, so a ramp turns the motion
 * upward instead of stopping it, and lets go where the ground drops away faster than the rider does (a ramp's lip).
 * What the slope does to that speed is [pull], for the rider to add.
 */
class SurfaceRide {

    /** Vertical metres per horizontal metre of the last followed motion. */
    var climb = 0f
        private set

    /** False in the air and on ground too steep to ride. */
    var following = false
        private set

    /** Of the ground last followed. */
    val normal = Vector3f(WORLD_UP)

    /** The part of the last velocity that only held the hover height: straight up, or off a steep face. */
    private val lift = Vector3f()

    /** Points away from the wall he flew up from; zero when there is none. */
    private val wall = Vector3f()

    private val stretch: Float get() = sqrt(1f + climb * climb)

    /** Speed along the surface of a body that moves at [horizontal]. */
    fun speed(horizontal: Float): Float = horizontal * stretch

    /** Speed along the surface of a body with [velocity]. */
    fun speed(velocity: Vector3f): Float =
        speed(GroundMath.horizontalLength(velocity.x - lift.x, velocity.z - lift.z))

    /**
     * Turns [velocity] along [ground] at [hoverHeight] above it; false when the rider is in the air, on ground too
     * steep to ride or leaving it, where only the vertical speed is left to physics. The horizontal part of [velocity]
     * is a speed along the surface when [alongSurface], else the body's own. Coming down on a slope he keeps the part
     * of his velocity that points along it. Off the top of a wall he flies straight up, to come down on it again with
     * all his speed. [weight] is what gravity adds to his fall until the next call (m/s): on a steep face it would
     * slip him down.
     */
    fun follow(
        ground: GroundInfo, hoverHeight: Float, velocity: Vector3f, alongSurface: Boolean, weight: Float = 0f,
    ): Boolean {
        ownHorizontal(velocity, alongSurface)
        val hover = hover(ground, hoverHeight).takeIf { ground.walkable }
        val rise = GroundMath.verticalOnSlope(velocity.x, velocity.z, ground.normal)
        val leaving = (velocity.y - lift.y - rise) * (if (ground.steep) ground.normal.y else 1f)
        val held = hover?.takeIf { leaving <= RELEASE_SPEED }
        if (held == null) {
            fly(velocity)
        } else {
            val back = ground.steep && wall.lengthSquared() > 0f
            normal.set(ground.normal)
            wall.zero()
            if (ground.steep && !alongSurface) slide(velocity, back) else roll(velocity, rise, back)
            hold(velocity, ground, held, weight)
        }
        return held != null
    }

    /** At the speed asked for; where he comes down, [whole] keeps all of his speed. */
    private fun roll(velocity: Vector3f, rise: Float, whole: Boolean) {
        val horizontal = GroundMath.horizontalLength(velocity.x, velocity.z)
        val along = speed(horizontal)
        val falling = velocity.y
        val caught = !following
        climb = if (horizontal > MIN_SPEED) rise / horizontal else 0f
        val kept = when {
            whole && falling * climb > 0f -> sqrt(horizontal * horizontal + falling * falling)
            caught -> ((along + falling * climb) / stretch).coerceAtLeast(0f)
            else -> along
        }
        val share = if (horizontal > MIN_SPEED) kept / stretch / horizontal else 1f
        velocity.mul(share).setComponent(1, rise * share)
    }

    private fun hold(velocity: Vector3f, ground: GroundInfo, hover: Float, weight: Float) {
        if (ground.steep) lift.set(ground.normal).mul(hover).add(0f, weight, 0f) else lift.set(0f, hover, 0f)
        velocity.add(lift)
        following = true
    }

    private fun ownHorizontal(velocity: Vector3f, alongSurface: Boolean) {
        val share = if (alongSurface) 1f / stretch else 1f
        velocity.x = velocity.x * share - if (alongSurface) 0f else lift.x
        velocity.z = velocity.z * share - if (alongSurface) 0f else lift.z
    }

    /** The body's own motion on a steep face, without what points into it or off it; [whole] keeps its speed. */
    private fun slide(velocity: Vector3f, whole: Boolean) {
        velocity.y -= lift.y
        val speed = velocity.length()
        velocity.fma(-velocity.dot(normal), normal)
        if (whole && velocity.length() > MIN_SPEED) velocity.normalize(speed)
        val horizontal = GroundMath.horizontalLength(velocity.x, velocity.z)
        climb = if (horizontal > MIN_SPEED) velocity.y / horizontal else 0f
    }

    private fun fly(velocity: Vector3f) {
        if (following && normal.y < WALL_Y && velocity.y > 0f) {
            wall.set(normal.x, 0f, normal.z).normalize()
            val inward = (-velocity.dot(wall)).coerceAtLeast(0f)
            velocity.y = sqrt(velocity.y * velocity.y + inward * inward)
        }
        val behind = Vector3f(wall)
        release()
        wall.set(behind)
        velocity.fma((-velocity.dot(wall)).coerceAtLeast(0f), wall)
    }

    /** Leaving the ground by a jump: [velocity] becomes the body's own again. */
    fun leave(velocity: Vector3f, alongSurface: Boolean) {
        ownHorizontal(velocity, alongSurface)
        fly(velocity)
    }

    fun release() {
        wall.zero()
        following = false
        climb = 0f
        lift.zero()
        normal.set(WORLD_UP)
    }

    companion object {

        /**
         * m/s² along ground with [normal] that [gravity] gives something on wheels heading for [yaw]: + downhill, 0
         * across the slope.
         */
        fun pull(normal: Vector3f, yaw: Float, gravity: Float): Float {
            val climb = GroundMath.verticalOnSlope(sin(yaw), cos(yaw), normal)
            return -gravity * climb / sqrt(1f + climb * climb)
        }

        private fun hover(ground: GroundInfo, height: Float): Float? {
            val short = height - ground.distance
            val curve = ground.found && short > 0f && ground.normal.y < SLOPE_Y
            if (!ground.steep && !curve) return MountMath.hoverVelocity(ground.found, ground.distance, height)
            return if (short < -STEEP_REACH) null else (short * STEEP_GAIN).coerceIn(-STEEP_MAX_SPEED, STEEP_MAX_SPEED)
        }

        /** The heading [yaw] turned by [angle] radians on ground with [normal]. */
        fun turned(normal: Vector3f, yaw: Float, angle: Float): Float {
            if (normal.y > ALMOST_LEVEL_Y) return yaw + angle
            val ahead = along(normal, yaw).rotateAxis(angle, normal.x, normal.y, normal.z)
            return yaw + MotionMath.wrapAngle(atan2(ahead.x, ahead.z) - yaw)
        }

        /**
         * Radians per second at which [gravity] turns something on wheels downhill that goes across a steep face at
         * [speed] toward [yaw]: nothing up to the steepest slope one walks on, where the wheels hold it.
         */
        fun slip(normal: Vector3f, yaw: Float, speed: Float, gravity: Float): Float {
            val loose = (1f - normal.y / STEEP_Y).coerceAtLeast(0f)
            val left = Vector3f(normal).cross(along(normal, yaw))
            return -gravity * left.y * loose / speed.coerceAtLeast(1f)
        }

        fun isSteep(normal: Vector3f): Boolean = normal.y < STEEP_Y

        private fun along(normal: Vector3f, yaw: Float): Vector3f {
            val x = sin(yaw)
            val z = cos(yaw)
            return Vector3f(x, GroundMath.verticalOnSlope(x, z, normal), z).normalize()
        }

        /** cos 50 degrees: steeper, a walker does not stand and wheels do not hold. */
        private const val STEEP_Y = 0.6428f

        /** Metres too far from a face at which he still rides it: falling along it he nears it slowly. */
        private const val STEEP_REACH = 0.06f

        /** cos 15 degrees. */
        private const val SLOPE_Y = 0.966f

        /** 1/s and m/s, both more than on the flat: a tight curve taken fast comes at him quickly. */
        private const val STEEP_GAIN = 24f
        private const val STEEP_MAX_SPEED = 4f

        /** cos 65 degrees: who leaves a face steeper than this at its top flies straight up. */
        private const val WALL_Y = 0.4226f
        private const val ALMOST_LEVEL_Y = 0.9999f
        private const val MIN_SPEED = 1e-3f

        /** m/s away from the surface. */
        private const val RELEASE_SPEED = 0.5f
    }
}
