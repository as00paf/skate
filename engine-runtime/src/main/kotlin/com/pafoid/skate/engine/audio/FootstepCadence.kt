package com.pafoid.skate.engine.audio

import org.joml.Vector3fc
import kotlin.math.max
import kotlin.math.sqrt

/**
 * When one character's feet sound, from its footing and velocity each frame. Animation `footstep` markers win:
 * while one came within [SurfaceAudioConfig.footstepMarkerTimeout] the cadence plays no step of its own. Without
 * markers it plays a step every stride travelled while standing; the stride lengthens with speed, so a sprint steps
 * faster than a walk but not in proportion. Touching down after a fall plays a landing instead of a step.
 * Pure: `AudioSystem` keeps one per character and turns what [update] returns into sounds.
 */
class FootstepCadence {

    enum class Footing {
        STANDING,
        AIRBORNE,

        /** Riding a board or a vehicle, or swimming: the feet are not the character's support. */
        OFF_FEET,
    }

    /** Progress towards the next step, in strides; a step plays at 1. */
    var phase = FIRST_STEP_PHASE
        private set

    private var wasStanding: Boolean? = null
    private var fallSpeed = 0f
    private var lastMarker = Float.NEGATIVE_INFINITY

    /** Speed of the last landing reported by [update], m/s downwards. */
    var impactSpeed = 0f
        private set

    /** A `footstep` marker played at [clock]: no stride steps until it times out. */
    fun marker(clock: Float) {
        lastMarker = clock
    }

    fun markersActive(clock: Float, config: SurfaceAudioConfig): Boolean =
        clock - lastMarker < config.footstepMarkerTimeout

    /**
     * [FOOTSTEP][SurfaceSoundKind.FOOTSTEP], [LAND][SurfaceSoundKind.LAND] (its speed in [impactSpeed]) or null, for
     * a frame of [dt] seconds at [velocity]. [Footing.OFF_FEET] plays nothing and lands on nothing afterwards.
     */
    fun update(
        dt: Float,
        clock: Float,
        footing: Footing,
        velocity: Vector3fc,
        config: SurfaceAudioConfig,
    ): SurfaceSoundKind? {
        val previous = wasStanding
        wasStanding = footing == Footing.STANDING
        if (footing != Footing.STANDING) {
            fallSpeed = if (footing == Footing.AIRBORNE) max(0f, -velocity.y()) else 0f
            phase = FIRST_STEP_PHASE
            return null
        }
        val landed = previous == false && land(velocity.y(), config)
        return if (landed) SurfaceSoundKind.LAND else stride(dt, clock, velocity, config)
    }

    /** True when the fall ends hard enough to be heard as a landing. */
    private fun land(vy: Float, config: SurfaceAudioConfig): Boolean {
        val impact = max(fallSpeed, -vy)
        fallSpeed = 0f
        if (impact >= config.minLandSpeed) impactSpeed = impact
        return impact >= config.minLandSpeed
    }

    private fun stride(dt: Float, clock: Float, velocity: Vector3fc, config: SurfaceAudioConfig): SurfaceSoundKind? {
        val speed = sqrt(velocity.x() * velocity.x() + velocity.z() * velocity.z())
        val moving = speed >= config.minFootstepSpeed && !markersActive(clock, config)
        phase = if (moving) phase + speed * dt / strideLength(speed, config) else FIRST_STEP_PHASE
        val stepped = phase >= 1f
        if (stepped) phase = (phase - 1f).coerceAtMost(FIRST_STEP_PHASE)
        return if (stepped) SurfaceSoundKind.FOOTSTEP else null
    }

    companion object {
        /** Starting to move, a step comes after half a stride rather than a whole one. */
        const val FIRST_STEP_PHASE = 0.5f

        fun strideLength(speed: Float, config: SurfaceAudioConfig): Float =
            config.minStrideLength + (config.maxStrideLength - config.minStrideLength) *
                SurfaceSounds.speedLevel(speed, config.fullFootstepSpeed)

        /** Footstep loudness at [speed] m/s: [SurfaceAudioConfig.minFootstepGain] at rest, 1 at full speed. */
        fun footstepGain(speed: Float, config: SurfaceAudioConfig): Float =
            config.minFootstepGain +
                (1f - config.minFootstepGain) * SurfaceSounds.speedLevel(speed, config.fullFootstepSpeed)
    }
}
