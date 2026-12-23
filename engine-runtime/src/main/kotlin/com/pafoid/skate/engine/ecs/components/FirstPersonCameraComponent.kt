package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f
import kotlin.jvm.Transient as JvmTransient

/**
 * Eases toward its pose at [followSharpness] (0 or less: no easing); in edit mode and in a paused Play it sits on that
 * pose. While it is the active camera of a running scene and [look] is on, the target's look input pitches the camera
 * and, while the target walks, turns its body: the target's `PlayerController` then holds the aim the walk faces and
 * ranged attacks fire along. Riding, swimming or climbing, the look only pitches. When the target dies the camera falls
 * to [deathEyeHeight] and tips over by [deathRoll].
 */
@Suppress("LongParameterList")
@Serializable
class FirstPersonCameraComponent(
    @GameObjectRef var targetName: String = "Skater",
    @Range(min = 0.0) var eyeHeight: Float = 1.6f,
    var forwardOffset: Float = 0.25f,
    var pitch: Float = 10f,
    var followSharpness: Float = 25f,
    var look: Boolean = true,
    /** Multiplier of the look input (degrees per frame from the input's own mouse/stick tuning). */
    @Range(min = 0.0, max = 10.0, step = 0.05) var lookSensitivity: Float = 1f,
    var invertY: Boolean = false,
    /** Highest look up, as a pitch in degrees (negative looks up). */
    @Range(min = -89.0, max = 89.0) var minPitch: Float = -80f,
    /** Lowest look down, as a pitch in degrees (positive looks down). */
    @Range(min = -89.0, max = 89.0) var maxPitch: Float = 80f,
    @Range(min = 0.0, max = 5.0, step = 0.05) var deathEyeHeight: Float = 0.25f,
    /** Degrees the view leans once down. */
    @Range(min = -180.0, max = 180.0) var deathRoll: Float = 50f,
    /** Seconds the fall takes; 0 is at once. */
    @Range(min = 0.0, max = 10.0, step = 0.05) var deathFallSeconds: Float = 0.7f,
) : Component() {

    @Transient @JvmTransient val state = FirstPersonCameraState()
}

/** Per-play state of a [FirstPersonCameraComponent]; [initialized] false makes the next update snap. */
class FirstPersonCameraState {
    var initialized = false
    /** [ComponentSettings] seen last frame: an edit snaps the camera to the new pose. */
    var settings: List<Any?>? = null
    val position = Vector3f()
    /** Camera yaw in degrees ([Transform.lookAt] convention). */
    var yaw = 0f
    /** Heading the look turned to (radians, 0 = +Z, the body's convention). */
    var lookYaw = 0f
    /** Pitch the look tilted to (degrees, + down). */
    var lookPitch = 0f

    /** 0 upright, 1 lying dead. */
    var fall = 0f

    /** This camera wrote an aim on its target's `PlayerController` (cleared when it stops looking). */
    var aiming = false
}
