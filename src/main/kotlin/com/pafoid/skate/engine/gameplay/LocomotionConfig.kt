package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import kotlinx.serialization.Serializable

/**
 * On-foot tuning as stored in a `*.character.json` preset (GPL-40 §2.1). At runtime the values live in
 * `LocomotionComponent` (and the ground part in `GroundStateComponent`); this class is the file format that the
 * inspector's "Load preset" / "Save preset" copy from and to, and the on-foot section of `SkateControllerConfig`.
 */
@Serializable
data class LocomotionConfig(
    val walkSpeed: Float = 2.5f,
    val runSpeed: Float = 7.5f,
    val acceleration: Float = 20f,
    val rotationSpeed: Float = 10f,
    /** Stick magnitude below which input is ignored. */
    val moveDeadZone: Float = 0.15f,
    /** Stick magnitude above which the character runs without sprint held. */
    val runInputThreshold: Float = 0.65f,
    /** Height of a held jump's apex above the take-off point, in metres, whatever the mass. */
    val jumpHeight: Float = 1f,
    /** Wind-up between pressing jump and leaving the ground. */
    val takeOffTime: Float = 0f,
    /** After walking off an edge, a jump still takes off for this long. */
    val coyoteTime: Float = 0.12f,
    /** A jump pressed this long before landing takes off on landing. */
    val jumpBufferTime: Float = 0.15f,
    /** Share of the rising speed kept when jump is released early (1: every jump reaches [jumpHeight]). */
    val jumpReleaseScale: Float = 0.5f,
    /** Minimum time airborne before landing can be detected (ground probe lags behind the take-off). */
    val minAirTime: Float = 0.15f,
    /** Fraction of ground acceleration available while airborne. 0 disables air control. */
    val airControl: Float = 0.3f,
    /** Ground detection, slopes, steps and snapping (copied to `GroundStateComponent`). */
    val ground: GroundConfig = GroundConfig(),
    /** Camera look sensitivities of this character's input. */
    val look: LookTuning = LookTuning(),
    /** Animation clip per [LocomotionState] name. */
    val animations: Map<String, String> = DEFAULT_ANIMATIONS,
) {
    companion object {
        val DEFAULT_ANIMATIONS: Map<String, String> = mapOf(
            "IDLE" to "idle",
            "WALK" to "walking",
            "RUN" to "running",
            "TAKEOFF" to "jump",
            "AIR" to "falling idle",
        )
    }
}

enum class LocomotionState { IDLE, WALK, RUN, TAKEOFF, AIR }
