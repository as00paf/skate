package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.swim.SwimState
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/**
 * Swimming for a player character (GPL-29 slice g1, `docs/design/GPL-29.md` §3–4). With the character's
 * `PlayerController.waterResponse` set to `SWIM`, `SwimSystem` takes over from walking once the body is
 * [enterFraction] under: the character treads water, swims on the surface camera-relative, dives with crouch and
 * swims underwater where the camera looks. Gravity is off while it swims and back when it leaves the water.
 *
 * The capsule stays upright; the body's pitch is the `swimPitch` animation parameter and its speed `swimSpeed`.
 */
@Serializable
class SwimComponent(
    /** Share of the body under water (0..1) at which swimming starts. */
    @Range(min = 0.0, max = 1.0, step = 0.01) var enterFraction: Float = 0.6f,
    /** Share of the body under water below which swimming stops (keep it under [enterFraction]). */
    @Range(min = 0.0, max = 1.0, step = 0.01) var exitFraction: Float = 0.45f,
    /** How high the top of the head floats above the surface while treading or swimming on it (m). */
    @Range(min = 0.0, max = 1.0) var surfaceHeadHeight: Float = 0.25f,
    /** How hard the surface hold pulls the head to its height (1/s). */
    @Range(min = 0.0) var surfaceSpring: Float = 4f,
    /** Depth a dive from the surface goes down (m). */
    @Range(min = 0.0) var diveDepth: Float = 1.2f,
    /** Length of a dive from the surface (s). */
    @Range(min = 0.05) var diveTime: Float = 0.6f,
    /** Time from reaching the surface to treading (s). */
    @Range(min = 0.0) var surfacingTime: Float = 0.3f,
    /** Swim speed on the surface (m/s). */
    @Range(min = 0.0) var surfaceSpeed: Float = 1.6f,
    /** Swim speed on the surface while sprinting (m/s). */
    @Range(min = 0.0) var surfaceSprintSpeed: Float = 2.6f,
    /** Swim speed underwater (m/s). */
    @Range(min = 0.0) var underSpeed: Float = 2f,
    /** Swim speed underwater while sprinting (m/s). */
    @Range(min = 0.0) var underSprintSpeed: Float = 3.2f,
    /** Top speed of rising and sinking (jump, crouch, the surface hold) (m/s). */
    @Range(min = 0.0) var verticalSpeed: Float = 1.5f,
    /** How fast the swim speed changes (m/s²); the water's drag. */
    @Range(min = 0.0) var acceleration: Float = 4f,
    /** How fast the body turns to its heading and pitch (1/s). */
    @Range(min = 0.0) var turnRate: Float = 6f,
    /** Vertical drift underwater with no input (m/s; negative sinks, positive floats up). */
    @Range(min = -2.0, max = 2.0) var neutralDrift: Float = 0f,
    /** The water's flow carries the swimmer. */
    var followFlow: Boolean = true,
    /** Looking down more than this (degrees) while swimming forward on the surface dives. */
    @Range(min = 0.0, max = 90.0) var diveLookPitch: Float = 35f,
    /** Stick dead zone (0..1) under which the swimmer treads or idles. */
    @Range(min = 0.0, max = 1.0, step = 0.01) var moveDeadZone: Float = 0.1f,
    /** Height of the swimming body for the submersion test (m). */
    @Range(min = 0.1) var bodyHeight: Float = 1.8f,
    /** Radius of the swimming body for the submersion test (m). */
    @Range(min = 0.05) var bodyRadius: Float = 0.3f,
    /** Breath held underwater, in seconds (GPL-29 §6A); 0 = unlimited. At 0 left the swimmer bails and respawns. */
    @Range(min = 0.0) var breathSeconds: Float = 20f,
    /** Seconds of breath regained per second with the head out of the water. */
    @Range(min = 0.0) var breathRefillRate: Float = 5f,
    /** Share of the breath (0..1) below which the HUD meter warns. */
    @Range(min = 0.0, max = 1.0, step = 0.01) var breathWarning: Float = 0.3f,
    /** Animation clip (controller state request) per swim state name. */
    var animations: Map<String, String> = LinkedHashMap(DEFAULT_ANIMATIONS),
) : Component() {

    /** What the swimmer does now. */
    @Transient var state: SwimState = SwimState.NONE
    /** Seconds in [state]. */
    @Transient var time: Float = 0f
    /** Swim velocity, flow left out (m/s). */
    @Transient val velocity: Vector3f = Vector3f()
    /** Body pitch for the animation (degrees, + up). */
    @Transient var pitch: Float = 0f
    /** The body's gravity scale before swimming, restored after; NaN while not swimming. */
    @Transient var savedGravityScale: Float = Float.NaN

    /** Breath left in seconds (NaN: full, the start of Play). */
    @Transient var breath: Float = Float.NaN
    /** The breath share last published in a `BreathChanged` (NaN: none yet). */
    @Transient var publishedBreath: Float = Float.NaN

    /** Breath left as a share (0..1); 1 when unlimited. */
    val breathFraction: Float get() = when {
        breathSeconds <= 0f || breath.isNaN() -> 1f
        else -> (breath / breathSeconds).coerceIn(0f, 1f)
    }

    /** Swimming now: the swim moves the body, walking waits. */
    val active: Boolean get() = state != SwimState.NONE

    /** The clip [state] asks for: [animations], else the default. */
    fun animationOf(state: SwimState): String? = animations[state.name] ?: DEFAULT_ANIMATIONS[state.name]

    override fun reset() {
        state = SwimState.NONE
        time = 0f
        velocity.zero()
        pitch = 0f
        savedGravityScale = Float.NaN
        breath = Float.NaN
        publishedBreath = Float.NaN
    }

    companion object {
        val DEFAULT_ANIMATIONS: Map<String, String> = mapOf(
            SwimState.TREAD.name to "swim_tread",
            SwimState.SURFACE_SWIM.name to "swim_surface",
            SwimState.DIVE.name to "swim_under",
            SwimState.UNDER_IDLE.name to "swim_under_idle",
            SwimState.UNDER_SWIM.name to "swim_under",
            SwimState.SURFACING.name to "swim_tread",
        )
    }
}
