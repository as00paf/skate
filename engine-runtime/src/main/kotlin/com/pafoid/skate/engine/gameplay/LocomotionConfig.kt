package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import kotlinx.serialization.Serializable

/** The preset file format; at runtime the values live in `LocomotionComponent` and `GroundStateComponent`. */
@Serializable
data class LocomotionConfig(
    val walkSpeed: Float = 2.5f,
    val runSpeed: Float = 8f,
    val acceleration: Float = 32f,
    val rotationSpeed: Float = 10f,
    val moveDeadZone: Float = 0.15f,
    /** Stick magnitude above which the character runs without sprint. */
    val runInputThreshold: Float = 0.65f,
    /** Metres above the take-off point, whatever the mass. */
    val jumpHeight: Float = 1f,
    val takeOffTime: Float = 0f,
    val coyoteTime: Float = 0.12f,
    val jumpBufferTime: Float = 0.15f,
    /** Share of the rising speed kept when jump is released early (1: every jump reaches [jumpHeight]). */
    val jumpReleaseScale: Float = 0.5f,
    /** The ground probe lags behind the take-off. */
    val minAirTime: Float = 0.15f,
    /** Fraction of ground acceleration while airborne. */
    val airControl: Float = 0.3f,
    /** Ground braking (m/s²) when the stick is released or eased; lower keeps the momentum longer. */
    val deceleration: Float = 28f,
    val ground: GroundConfig = GroundConfig(),
    val look: LookTuning = LookTuning(),
    val animations: Map<String, String> = DEFAULT_ANIMATIONS,
) {
    companion object {
        val DEFAULT_ANIMATIONS: Map<String, String> = mapOf(
            "IDLE" to "idle",
            "WALK" to "walking",
            "RUN" to "running",
            "TAKEOFF" to "jump",
            "AIR" to "falling idle",
            PostureMath.CROUCH_IDLE to "crouch_idle",
            PostureMath.CROUCH_WALK to "crouch_walk",
            Posture.SLIDE.name to "run_slide",
            Posture.CRAWL.name to "crawl",
            PostureMath.BALANCE to "balance",
        )
    }
}

enum class LocomotionState { IDLE, WALK, RUN, TAKEOFF, AIR }
