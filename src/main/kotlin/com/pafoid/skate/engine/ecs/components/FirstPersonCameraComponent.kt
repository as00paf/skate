package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/**
 * First-person camera (GPL-22), put on a camera object; `CameraCycleSystem` drives it while the scene runs. The camera
 * sits [eyeHeight] above the object named [targetName], [forwardOffset] ahead of it (clear of the head mesh), looks
 * the way the target faces, tilted down by [pitch] degrees, and eases toward that pose at [followSharpness] (0 or less:
 * no easing). In edit mode and in a paused Play it sits on that pose, and any edit applies on the next frame (ECS-21).
 *
 * Mouse/stick look (GPL-73): while it is the active camera of a running scene and [look] is on, the target's look input
 * ([InputStateComponent.cameraLook], scaled by [lookSensitivity]) pitches the camera between [minPitch] and [maxPitch]
 * (starting at [pitch]) and, while the target walks, turns its body: the target's `PlayerController` then holds the
 * aim (`aimYaw`, `aimPitch`) that the walk faces and ranged attacks fire along. Riding, swimming or climbing, the look
 * only pitches and the view follows the body's heading.
 */
@Serializable
class FirstPersonCameraComponent(
    @GameObjectRef var targetName: String = "Skater",
    var eyeHeight: Float = 1.6f,
    var forwardOffset: Float = 0.25f,
    var pitch: Float = 10f,
    var followSharpness: Float = 25f,
    /** The look input turns the body and pitches the camera (GPL-73); off, the camera keeps [pitch] and the body's facing. */
    var look: Boolean = true,
    /** Multiplier of the look input (degrees per frame from the input's own mouse/stick tuning). */
    @Range(min = 0.0, max = 10.0, step = 0.05) var lookSensitivity: Float = 1f,
    /** Moving the mouse or stick up looks down. */
    var invertY: Boolean = false,
    /** Highest look up, as a pitch in degrees (negative looks up). */
    @Range(min = -89.0, max = 89.0) var minPitch: Float = -80f,
    /** Lowest look down, as a pitch in degrees (positive looks down). */
    @Range(min = -89.0, max = 89.0) var maxPitch: Float = 80f,
) : Component() {

    /** Runtime state, rebuilt on each Play (not saved, not shown in the inspector). */
    @Transient @kotlin.jvm.Transient val state = FirstPersonCameraState()
}

/** Per-play state of a [FirstPersonCameraComponent]; [initialized] false makes the next update snap. */
class FirstPersonCameraState {
    var initialized = false
    /** [ComponentSettings] seen last frame: an edit snaps the camera to the new pose (ECS-21). */
    var settings: List<Any?>? = null
    val position = Vector3f()
    /** Camera yaw in degrees ([Transform.lookAt] convention). */
    var yaw = 0f
    /** Heading the look turned to (radians, 0 = +Z, the body's convention). */
    var lookYaw = 0f
    /** Pitch the look tilted to (degrees, + down). */
    var lookPitch = 0f
    /** This camera wrote an aim on its target's `PlayerController` (cleared when it stops looking). */
    var aiming = false
}
