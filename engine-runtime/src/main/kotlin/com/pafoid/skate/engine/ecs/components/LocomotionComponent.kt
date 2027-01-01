package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.Landing
import com.pafoid.skate.engine.gameplay.LandingTuning
import com.pafoid.skate.engine.gameplay.LocomotionConfig
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.LookTuning
import com.pafoid.skate.engine.gameplay.Posture
import com.pafoid.skate.engine.gameplay.PostureTuning
import com.pafoid.skate.engine.gameplay.PushOffTuning
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/** One serialized field per tunable; the signature changed with each new tunable. */
@Suppress("LongParameterList")
@Serializable
class LocomotionComponent(
    @Range(min = 0.0) var walkSpeed: Float = 2.5f,
    @Range(min = 0.0) var runSpeed: Float = 8f,
    /** The walk and run clip get steps that fit these speeds, so that a planted foot does not slide. */
    var fitStride: Boolean = true,
    @Range(min = 0.0) var acceleration: Float = 32f,
    /** Ground braking when the stick is released or eased (m/s²): lower slides further. */
    @Range(min = 0.0) var deceleration: Float = 28f,
    @Range(min = 0.0) var rotationSpeed: Float = 10f,
    /** Stick deflection (0..1) below which the character stands still. */
    @Range(min = 0.0, max = 1.0) var moveDeadZone: Float = 0.15f,
    /** Stick deflection (0..1) from which the character runs. */
    @Range(min = 0.0, max = 1.0) var runInputThreshold: Float = 0.65f,
    /** Height of a held jump's apex above the take-off point (m), whatever the mass. */
    @Range(min = 0.0) var jumpHeight: Float = 1f,
    /** Wind-up between the jump press and leaving the ground (s). */
    @Range(min = 0.0) var takeOffTime: Float = 0f,
    /** After walking off an edge, a jump still takes off for this long (s). */
    @Range(min = 0.0) var coyoteTime: Float = 0.12f,
    /** A jump pressed this long before landing takes off on landing (s). */
    @Range(min = 0.0) var jumpBufferTime: Float = 0.15f,
    /** Share of the rising speed kept when jump is released early (1: every jump reaches [jumpHeight]). */
    @Range(min = 0.0, max = 1.0) var jumpReleaseScale: Float = 0.5f,
    @Range(min = 0.0) var minAirTime: Float = 0.15f,
    /** Share of ground acceleration kept in the air (0: none, 1: full). */
    @Range(min = 0.0, max = 1.0) var airControl: Float = 0.3f,
    @Range(min = 0.0, max = 1.0) var crouchSpeedScale: Float = 0.5f,
    /** How far AIs hear each running stride (m; 0: silent). */
    @Range(min = 0.0, max = 100.0) var runNoise: Float = 6f,
    /** How far AIs hear a landing (m; 0: silent). */
    @Range(min = 0.0, max = 100.0) var landNoise: Float = 8f,
    var lookStickSensitivity: Float = 2.0f,
    var lookMouseSensitivity: Float = 0.1f,
    var postureTuning: PostureTuning = PostureTuning(),
    var landingTuning: LandingTuning = LandingTuning(),
    var pushOffTuning: PushOffTuning = PushOffTuning(),
    /** Each component holds its own copy, never a shared map. */
    var animations: Map<String, String> = LinkedHashMap(LocomotionConfig.DEFAULT_ANIMATIONS),
) : Component() {

    @Transient
    var state: LocomotionState = LocomotionState.IDLE

    @Transient
    var stateTime: Float = 0f

    @Transient
    var previousState: LocomotionState? = null

    /** Current horizontal speed toward the input direction, in m/s. */
    @Transient
    var speed: Float = 0f

    @Transient
    var strideNoiseIn: Float = 0f

    @Transient
    var airborneTime: Float = 0f

    /** Seconds the last jump press stays buffered. */
    @Transient
    var jumpBuffer: Float = 0f

    /** Rising from a jump that releasing the button may still cut short. */
    /** This frame's jump press let go of something, so it does not jump. */
    @Transient
    var jumpUsed: Boolean = false

    /** Seconds left of a crouch pressed in the air or during a climb. */
    @Transient
    var crouchBuffer: Float = 0f

    @Transient
    var jumpRising: Boolean = false

    /** The walking rules ran this frame, whichever system called them: the pending motion is their own. */
    @Transient
    var stepped: Boolean = false

    /** In the air from a jump, not from an edge. */
    @Transient
    var launched: Boolean = false

    /** Seconds since the feet pushed off, negative during a wind-up; NaN: no push-off shows. */
    @Transient
    var pushOffTime: Float = Float.NaN

    /** Its key in [animations]. */
    @Transient
    var pushOffPose: String = ""

    @Transient
    val heading: Vector3f = Vector3f()

    @Transient
    var posture: Posture = Posture.STAND

    @Transient
    var postureTime: Float = 0f

    /** Crouch was held last frame: a press is its first frame. */
    @Transient
    var crouchHeld: Boolean = false

    /** The body was told to crouch last frame, so it may still be low. */
    @Transient
    var crouchAsked: Boolean = false

    /** Fastest fall (m/s, downward positive) since leaving the ground. */
    @Transient
    var fallSpeed: Float = 0f

    @Transient
    var landing: Landing = Landing.NONE

    @Transient
    var landingTime: Float = 0f

    /** On ground narrower than `PostureTuning.balanceMaxWidth`. */
    @Transient
    var balancing: Boolean = false

    @Transient
    var speedScale: Float = 1f

    val look: LookTuning get() = LookTuning(lookStickSensitivity, lookMouseSensitivity)

    fun applyPreset(config: LocomotionConfig) {
        walkSpeed = config.walkSpeed
        runSpeed = config.runSpeed
        acceleration = config.acceleration
        deceleration = config.deceleration
        rotationSpeed = config.rotationSpeed
        moveDeadZone = config.moveDeadZone
        runInputThreshold = config.runInputThreshold
        jumpHeight = config.jumpHeight
        takeOffTime = config.takeOffTime
        coyoteTime = config.coyoteTime
        jumpBufferTime = config.jumpBufferTime
        jumpReleaseScale = config.jumpReleaseScale
        minAirTime = config.minAirTime
        airControl = config.airControl
        lookStickSensitivity = config.look.stickSensitivity
        lookMouseSensitivity = config.look.mouseSensitivity
        animations = LinkedHashMap(config.animations)
    }

    fun toPreset(ground: GroundConfig = GroundConfig()): LocomotionConfig = LocomotionConfig(
        walkSpeed, runSpeed, acceleration, rotationSpeed, moveDeadZone, runInputThreshold, jumpHeight, takeOffTime,
        coyoteTime, jumpBufferTime, jumpReleaseScale, minAirTime, airControl, deceleration, ground, look,
        LinkedHashMap(animations),
    )

    override fun reset() {
        state = LocomotionState.IDLE
        stateTime = 0f
        previousState = null
        speed = 0f
        heading.zero()
        airborneTime = 0f
        jumpBuffer = 0f
        crouchBuffer = 0f
        jumpUsed = false
        jumpRising = false
        stepped = false
        launched = false
        pushOffTime = Float.NaN
        pushOffPose = ""
        speedScale = 1f
        posture = Posture.STAND
        postureTime = 0f
        crouchHeld = false
        crouchAsked = false
        fallSpeed = 0f
        landing = Landing.NONE
        landingTime = 0f
        balancing = false
    }
}

fun locomotionOf(config: LocomotionConfig) = LocomotionComponent().also { it.applyPreset(config) }
