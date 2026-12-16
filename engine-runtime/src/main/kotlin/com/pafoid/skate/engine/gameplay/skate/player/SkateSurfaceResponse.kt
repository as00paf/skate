package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import kotlin.math.exp

/** Every rule takes a null surface (unknown, or the response turned off) as "rides like before". */
object SkateSurfaceResponse {

    /** The surface slows, steers and holds the wheels in these. */
    private val ROLLING = setOf(SkateState.IDLE, SkateState.PUSH, SkateState.RIDE, SkateState.MANUAL)

    fun roll(speed: Float, surface: SurfaceType?, tuning: SurfaceResponseTuning, dt: Float): Float {
        surface ?: return speed
        val loss = (surface.rollingResistance * tuning.rollingResistanceScale * dt).coerceIn(0f, 1f)
        return speed * (1f - loss)
    }

    /** On a slippery surface the travel turns from [current] toward [wanted] at a grip-scaled rate, so a carve slides. */
    fun travelYaw(wanted: Float, current: Float, surface: SurfaceType?, tuning: SurfaceResponseTuning, dt: Float): Float {
        surface ?: return wanted
        if (!current.isFinite() || surface.skateGrip >= tuning.fullGrip || tuning.fullGrip <= 0f) return wanted
        val rate = tuning.slideRecovery * (surface.skateGrip / tuning.fullGrip).coerceAtLeast(0f)
        val follow = 1f - exp(-rate * dt)
        return current + MotionMath.wrapAngle(wanted - current) * follow
    }

    /** False on deep snow, sand, grass: it rolls on what it has. */
    fun canPush(surface: SurfaceType?): Boolean = surface?.pushable ?: true

    /** Rolling on a slow surface below [SurfaceResponseTuning.stepOffSpeed]. No bail: it walks on. */
    fun stepsOff(state: SkateState, grounded: Boolean, speed: Float, surface: SurfaceType?, tuning: SurfaceResponseTuning): Boolean {
        surface ?: return false
        return grounded && state in ROLLING && speed < tuning.stepOffSpeed &&
            surface.rollingResistance * tuning.rollingResistanceScale >= tuning.stepOffResistance
    }

    /** Deeper sink, softer landing. */
    fun landingImpact(fallSpeed: Float, surface: SurfaceType?, tuning: SurfaceResponseTuning): Float {
        surface ?: return fallSpeed
        val absorbed = (surface.sinkDepth * tuning.impactAbsorbPerMetre).coerceIn(0f, tuning.maxImpactAbsorb.coerceIn(0f, 1f))
        return fallSpeed * (1f - absorbed)
    }

    fun walkScale(surface: SurfaceType?, tuning: SurfaceResponseTuning): Float {
        surface ?: return 1f
        val floor = tuning.minWalkScale.coerceIn(0f, 1f)
        return (1f - surface.sinkDepth * tuning.walkSlowPerMetre).coerceIn(floor, 1f)
    }

    /** Metres; the collider is not changed. */
    fun sink(surface: SurfaceType?, tuning: SurfaceResponseTuning): Float =
        surface?.let { (it.sinkDepth * tuning.sinkScale).coerceAtLeast(0f) } ?: 0f
}
