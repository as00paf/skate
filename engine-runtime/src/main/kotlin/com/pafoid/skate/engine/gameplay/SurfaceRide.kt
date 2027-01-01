package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import org.joml.Vector3f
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

    /** The part of the last vertical speed that only corrected the hover height. */
    private var lift = 0f

    private val stretch: Float get() = sqrt(1f + climb * climb)

    /** Speed along the surface of a body that moves at [horizontal]. */
    fun speed(horizontal: Float): Float = horizontal * stretch

    /**
     * Turns [velocity] along [ground] at [hoverHeight] above it; false when the rider is in the air, on ground too
     * steep to ride or leaving it, where only the vertical speed is left to physics. The horizontal part of [velocity]
     * is a speed along the surface when [alongSurface], else the body's own. Coming down on a slope he keeps the part
     * of his velocity that points along it.
     */
    fun follow(ground: GroundInfo, hoverHeight: Float, velocity: Vector3f, alongSurface: Boolean): Boolean {
        val horizontalShare = if (alongSurface) 1f / stretch else 1f
        velocity.x *= horizontalShare
        velocity.z *= horizontalShare
        val hover = MountMath.hoverVelocity(ground.found, ground.distance, hoverHeight).takeIf { ground.walkable }
        val rise = GroundMath.verticalOnSlope(velocity.x, velocity.z, ground.normal)
        if (hover == null || velocity.y - lift - rise > RELEASE_SPEED) {
            release()
            return false
        }
        val horizontal = GroundMath.horizontalLength(velocity.x, velocity.z)
        val along = speed(horizontal)
        val falling = velocity.y
        val caught = !following
        climb = if (horizontal > MIN_SPEED) rise / horizontal else 0f
        lift = hover
        val kept = if (caught) ((along + falling * climb) / stretch).coerceAtLeast(0f) else along
        val share = if (horizontal > MIN_SPEED) kept / stretch / horizontal else 1f
        velocity.x *= share
        velocity.z *= share
        velocity.y = rise * share + hover
        following = true
        return true
    }

    /** Leaving the ground by a jump: [velocity] becomes the body's own again. */
    fun leave(velocity: Vector3f, alongSurface: Boolean) {
        val share = if (alongSurface) 1f / stretch else 1f
        velocity.x *= share
        velocity.z *= share
        release()
    }

    fun release() {
        following = false
        climb = 0f
        lift = 0f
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

        private const val MIN_SPEED = 1e-3f

        /** m/s away from the surface. */
        private const val RELEASE_SPEED = 0.5f
    }
}
