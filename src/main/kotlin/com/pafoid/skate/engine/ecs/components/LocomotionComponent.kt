package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.LocomotionConfig
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.LookTuning
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
class LocomotionComponent(
    @Range(min = 0.0) var walkSpeed: Float = 2.5f,
    @Range(min = 0.0) var runSpeed: Float = 7.5f,
    @Range(min = 0.0) var acceleration: Float = 20f,
    @Range(min = 0.0) var rotationSpeed: Float = 10f,
    /** Stick deflection (0..1) below which the character stands still. */
    @Range(min = 0.0, max = 1.0) var moveDeadZone: Float = 0.15f,
    /** Stick deflection (0..1) from which the character runs. */
    @Range(min = 0.0, max = 1.0) var runInputThreshold: Float = 0.65f,
    @Range(min = 0.0) var jumpImpulse: Float = 300f,
    @Range(min = 0.0) var takeOffTime: Float = 0.9f,
    @Range(min = 0.0) var coyoteTime: Float = 0.1f,
    @Range(min = 0.0) var minAirTime: Float = 0.15f,
    /** Share of ground steering kept in the air (0: none, 1: full). */
    @Range(min = 0.0, max = 1.0) var airControl: Float = 0.2f,
    @Range(min = 0.0, max = 1.0) var crouchSpeedScale: Float = 0.5f,
    /** How far AIs hear each running stride (m; 0: silent). */
    @Range(min = 0.0, max = 100.0) var runNoise: Float = 6f,
    /** How far AIs hear a landing (m; 0: silent). */
    @Range(min = 0.0, max = 100.0) var landNoise: Float = 8f,
    var lookStickSensitivity: Float = 2.0f,
    var lookMouseSensitivity: Float = 0.1f,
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

    @Transient
    var speedScale: Float = 1f

    val look: LookTuning get() = LookTuning(lookStickSensitivity, lookMouseSensitivity)

    fun applyPreset(config: LocomotionConfig) {
        walkSpeed = config.walkSpeed
        runSpeed = config.runSpeed
        acceleration = config.acceleration
        rotationSpeed = config.rotationSpeed
        moveDeadZone = config.moveDeadZone
        runInputThreshold = config.runInputThreshold
        jumpImpulse = config.jumpImpulse
        takeOffTime = config.takeOffTime
        coyoteTime = config.coyoteTime
        minAirTime = config.minAirTime
        airControl = config.airControl
        lookStickSensitivity = config.look.stickSensitivity
        lookMouseSensitivity = config.look.mouseSensitivity
        animations = LinkedHashMap(config.animations)
    }

    fun toPreset(ground: GroundConfig = GroundConfig()): LocomotionConfig = LocomotionConfig(
        walkSpeed, runSpeed, acceleration, rotationSpeed, moveDeadZone, runInputThreshold, jumpImpulse, takeOffTime,
        coyoteTime, minAirTime, airControl, ground, look, LinkedHashMap(animations),
    )

    override fun reset() {
        state = LocomotionState.IDLE
        stateTime = 0f
        previousState = null
        speed = 0f
        airborneTime = 0f
        speedScale = 1f
    }
}

fun locomotionOf(config: LocomotionConfig) = LocomotionComponent().also { it.applyPreset(config) }
