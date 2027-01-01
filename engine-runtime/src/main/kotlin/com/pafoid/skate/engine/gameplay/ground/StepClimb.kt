package com.pafoid.skate.engine.gameplay.ground

import org.joml.Vector3f

/** An upright face [distance] metres ahead of the feet, whose top is [height] above them. */
data class StepAhead(val height: Float, val distance: Float)

/**
 * Raises a walker onto a curb or stair while it closes in on its face, and holds the feet at the top until they are
 * over it. The vertical speed only ever covers the height that is left, so nothing of it remains after the step.
 */
class StepClimb {

    var active = false
        private set

    /** Height still to rise (m), as of the last [track]. */
    var remaining = 0f
        private set

    /** Metres from where the climb started to the top of the step; 0 without a climb. */
    var height = 0f
        private set

    /** Horizontal metres to the face; negative once the feet are past it. */
    private var distance = 0f

    private val face = Vector3f()
    private val direction = Vector3f()
    private var topY = 0f

    /**
     * Follows [feet] moving along [heading]. A [step] starts a climb when the walker is [standing], and
     * takes over from the last one once the feet are past its face, as on a stair.
     */
    fun track(feet: Vector3f, heading: Vector3f, standing: Boolean, step: StepAhead?, config: GroundConfig) {
        val length = GroundMath.horizontalLength(heading.x, heading.z)
        if (length < MIN_HEADING) {
            cancel()
            return
        }
        if (active) measure(feet)
        val next = if (active) distance <= 0f && remaining <= config.groundedDistance else standing
        if (step != null && next) {
            active = true
            direction.set(heading.x / length, 0f, heading.z / length)
            face.set(direction).mul(step.distance).add(feet)
            topY = feet.y + step.height
            height = step.height
            measure(feet)
            return
        }
        val turnedAway = direction.x * heading.x + direction.z * heading.z <= 0f
        if (turnedAway || distance < -config.sampleRadius || distance > config.stepProbeDistance) cancel()
    }

    /** Vertical speed (m/s) at [speed] along the ground: the top is reached [clearance] before the face. */
    fun velocity(speed: Float, dt: Float, maxSpeed: Float): Float {
        if (remaining <= 0f) return 0f
        val approach = speed * remaining / (distance - clearance(speed)).coerceAtLeast(MIN_RUN)
        val fastest = remaining / dt.coerceAtLeast(PHYSICS_STEP)
        return approach.coerceAtLeast(MIN_SPEED).coerceAtMost(minOf(fastest, maxSpeed))
    }

    fun cancel() {
        active = false
        remaining = 0f
        height = 0f
    }

    private fun measure(feet: Vector3f) {
        distance = (face.x - feet.x) * direction.x + (face.z - feet.z) * direction.z
        remaining = topY - feet.y
    }

    companion object {
        private const val MIN_HEADING = 1e-3f

        /** Metres before the face where a round body would otherwise catch the edge. */
        private const val CLEARANCE = 0.1f
        private const val MIN_RUN = 0.01f
        private const val MIN_SPEED = 1.5f

        /** A frame can be shorter than the physics step its velocity is held for. */
        private const val PHYSICS_STEP = 1f / 60f

        /** Metres before a face of [height] where a climb at [speed] starts, to be up in time at [maxRise] m/s. */
        fun runUp(height: Float, speed: Float, maxRise: Float): Float =
            clearance(speed) + speed * (height / maxRise.coerceAtLeast(MIN_SPEED) + PHYSICS_STEP)

        /** A body answers a speed a physics step late, and the last of the rise takes one more. */
        private fun clearance(speed: Float): Float = CLEARANCE + 2f * speed * PHYSICS_STEP
    }
}
