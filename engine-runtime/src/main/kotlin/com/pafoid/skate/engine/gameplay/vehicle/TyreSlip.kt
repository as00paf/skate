package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.components.TyreEffectsComponent
import com.pafoid.skate.engine.ecs.components.WheelState
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max

/** How far one wheel is over the limits of a [TyreEffectsComponent]. */
internal class TyreSlip {
    /** How much faster than the ground the tyre's surface moves, in m/s; negative under braking. */
    private var surplus = 0f
    private val along = Vector3f()

    /** 0 up to the limits, then up to 1. Call it every fixed step; [velocity] is the vehicle's, in world space. */
    fun level(wheel: WheelState, radius: Float, velocity: Vector3fc, limits: TyreEffectsComponent, dt: Float): Float {
        if (!wheel.grounded) {
            surplus = 0f
            return 0f
        }
        val groundSpeed = velocity.fma(-velocity.dot(wheel.contactNormal), wheel.contactNormal, along).length()
        val rolling = groundSpeed * abs(cos(wheel.lateralSlip))
        surplus += (abs(wheel.angularVelocity) * radius - rolling - surplus) * dt / (AVERAGE_SECONDS + dt)
        val slide = over(Math.toDegrees(abs(wheel.lateralSlip).toDouble()).toFloat(), limits.slipAngle)
        val lock = if (rolling > 0f) over(-surplus / rolling, limits.lockSlip) else 0f
        val moving = ((groundSpeed - FROM_SPEED) / (FULL_SPEED - FROM_SPEED)).coerceIn(0f, 1f)
        return max(moving * max(slide, lock), over(surplus, limits.spinSpeed))
    }

    private fun over(slip: Float, limit: Float): Float {
        if (slip <= limit) return 0f
        return if (limit > 0f) ((slip - limit) / (limit * (FULL - 1f))).coerceAtMost(1f) else 1f
    }

    private companion object {
        /** In the solvers' tyre model a wheel at its limit can roll and lock, or spin, in turns, one step each. */
        const val AVERAGE_SECONDS = 0.1f

        /** Times its limit at which a slip counts in full. */
        const val FULL = 1.6f

        /** Ground speeds in m/s from which slides and locked wheels count, and count in full. */
        const val FROM_SPEED = 1f
        const val FULL_SPEED = 4f
    }
}
