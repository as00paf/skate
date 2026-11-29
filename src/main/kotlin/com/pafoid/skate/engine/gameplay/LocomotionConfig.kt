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
    val jumpImpulse: Float = 300f,
    /** Wind-up between pressing jump and leaving the ground. */
    val takeOffTime: Float = 0.9f,
    /** Grace time after leaving the ground before the character counts as airborne. */
    val coyoteTime: Float = 0.1f,
    /** Minimum time airborne before landing can be detected (ground probe lags behind the impulse). */
    val minAirTime: Float = 0.15f,
    /** Fraction of ground acceleration available while airborne. 0 disables air control. */
    val airControl: Float = 0.2f,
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
