package com.pafoid.skate.game.player

import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import kotlin.math.exp

/**
 * How the surface under the skater changes its riding and walking (GPL-49, REN-44 §5): the surface's values
 * ([SurfaceType]) scaled by the skater's [SurfaceResponseTuning]. Every rule takes a null surface (unknown, or the
 * response turned off) as "rides like before". Pure: no ECS, window or GL.
 */
object SkateSurfaceResponse {

    /** States in which the wheels roll on the ground (and the surface slows, steers and holds them). */
    private val ROLLING = setOf(SkateState.IDLE, SkateState.PUSH, SkateState.RIDE, SkateState.MANUAL)

    /** [speed] after [dt] of the surface's rolling resistance (fraction of speed lost per second). */
    fun roll(speed: Float, surface: SurfaceType?, tuning: SurfaceResponseTuning, dt: Float): Float {
        surface ?: return speed
        val loss = (surface.rollingResistance * tuning.rollingResistanceScale * dt).coerceIn(0f, 1f)
        return speed * (1f - loss)
    }

    /**
     * The heading the board travels along this frame: [wanted] (where the board points) on a gripping surface; on a
     * slippery one (grip under [SurfaceResponseTuning.fullGrip]) the travel turns from [current] (the velocity's
     * heading, NaN when standing) toward it at [SurfaceResponseTuning.slideRecovery] scaled by the grip, so a carve
     * slides.
     */
    fun travelYaw(wanted: Float, current: Float, surface: SurfaceType?, tuning: SurfaceResponseTuning, dt: Float): Float {
        surface ?: return wanted
        if (!current.isFinite() || surface.skateGrip >= tuning.fullGrip || tuning.fullGrip <= 0f) return wanted
        val rate = tuning.slideRecovery * (surface.skateGrip / tuning.fullGrip).coerceAtLeast(0f)
        val follow = 1f - exp(-rate * dt)
        return current + MotionMath.wrapAngle(wanted - current) * follow
    }

    /** Whether the skater can push off here (false on deep snow, sand, grass...: it rolls on what it has). */
    fun canPush(surface: SurfaceType?): Boolean = surface?.pushable ?: true

    /**
     * Whether the skater steps off the board now (human Q7): rolling on the ground of a slow surface (rolling
     * resistance at least [SurfaceResponseTuning.stepOffResistance], e.g. sand) below
     * [SurfaceResponseTuning.stepOffSpeed]. No bail: it walks on.
     */
    fun stepsOff(state: SkateState, grounded: Boolean, speed: Float, surface: SurfaceType?, tuning: SurfaceResponseTuning): Boolean {
        surface ?: return false
        return grounded && state in ROLLING && speed < tuning.stepOffSpeed &&
            surface.rollingResistance * tuning.rollingResistanceScale >= tuning.stepOffResistance
    }

    /** The landing impact (fall speed, m/s) left after a soft surface absorbed part of it: deeper sink, softer landing. */
    fun landingImpact(fallSpeed: Float, surface: SurfaceType?, tuning: SurfaceResponseTuning): Float {
        surface ?: return fallSpeed
        val absorbed = (surface.sinkDepth * tuning.impactAbsorbPerMetre).coerceIn(0f, tuning.maxImpactAbsorb.coerceIn(0f, 1f))
        return fallSpeed * (1f - absorbed)
    }

    /** Walking speed as a share of the normal one: deep snow is slower. */
    fun walkScale(surface: SurfaceType?, tuning: SurfaceResponseTuning): Float {
        surface ?: return 1f
        val floor = tuning.minWalkScale.coerceIn(0f, 1f)
        return (1f - surface.sinkDepth * tuning.walkSlowPerMetre).coerceIn(floor, 1f)
    }

    /** How far the riding skater and its board sit lower in the surface (m); the collider is not changed. */
    fun sink(surface: SurfaceType?, tuning: SurfaceResponseTuning): Float =
        surface?.let { (it.sinkDepth * tuning.sinkScale).coerceAtLeast(0f) } ?: 0f
}
