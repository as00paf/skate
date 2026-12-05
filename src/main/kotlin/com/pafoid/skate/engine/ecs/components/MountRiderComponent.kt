package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.CameraPreset
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * A character that can get on and off a mount in the scene: a board, a vehicle, a horse (GPL-40 §2.1). The serialized
 * fields are the tuning, edited in the inspector; the character's game logic decides when to mount (the skater's
 * toggle), and `MountSystem` places the rider and the mount. The `@Transient` fields are the live state.
 */
@Serializable
class MountRiderComponent(
    /** Name of the scene object that is mounted. */
    @GameObjectRef var mountTargetName: String = "",
    /** Max distance in meters between the character and the mount to get on. */
    @Range(min = 0.0) var range: Float = 1.5f,
    /**
     * Mount centre relative to the rider's feet, in the rider's heading frame (+Z forward, the board's nose).
     * Mounting snaps the rider onto the mount with this offset; while ridden the mount follows it.
     */
    @Contextual var mountOffset: Vector3f = Vector3f(),
    /** Height in meters the feet stand above the ground while mounted (the mount's thickness). */
    @Range(min = 0.0) var rideHeight: Float = 0f,
    /** Starts every Play on the mount. */
    var startMounted: Boolean = false,
    /** Gives a follow camera the walk and ride framing below (a camera with "Use Player Presets" on). */
    var cameraPresets: Boolean = false,
    @Range(min = 0.0) var walkCameraDistance: Float = 4f,
    var walkCameraHeight: Float = 1.4f,
    @Range(min = 0.0) var rideCameraDistance: Float = 6f,
    var rideCameraHeight: Float = 1.0f,
) : Component() {

    /** On the mount now. */
    @Transient
    var mounted: Boolean = startMounted

    /** Distance in meters to the mount this frame (NaN: no mount object in the scene). */
    @Transient
    var mountDistance: Float = Float.NaN

    /** Extra rotation of the ridden mount in its own frame (a board spinning through a trick), or null. Visual only. */
    @Transient
    var mountSpin: Quaternionf? = null

    /**
     * Flick of the ridden mount (GPL-46, a board's pop): meters in its heading frame (+Y up, +Z forward), then
     * [mountFlickRotation] in its own frame, under [mountSpin]. The rider's feet follow it, not the spin. Visual only.
     */
    @Transient
    val mountFlickOffset: Vector3f = Vector3f()

    @Transient
    val mountFlickRotation: Quaternionf = Quaternionf()

    /** Camera framing for the current mode, or null to leave the camera alone. */
    val cameraPreset: CameraPreset?
        get() = when {
            !cameraPresets -> null
            mounted -> CameraPreset(rideCameraDistance, rideCameraHeight)
            else -> CameraPreset(walkCameraDistance, walkCameraHeight)
        }

    /** Back to the start of Play: on the mount when [startMounted], no spin. */
    override fun reset() {
        mounted = startMounted
        mountDistance = Float.NaN
        mountSpin = null
        mountFlickOffset.zero()
        mountFlickRotation.identity()
    }
}
