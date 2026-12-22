package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * What the renderer draws while [com.pafoid.skate.engine.render.renderer.Renderer.capture] is set: the game's view as an
 * exported game draws it, with no editor overlays (grid, debug lines, gizmos, selection outline, picking). The frame
 * size is the renderer's: call `Engine.resizeFrameBuffer` before simulating, so the game UI lays out at that size.
 *
 * @param ui false: the game UI is not drawn.
 */
data class CaptureView(
    val camera: CaptureCamera = CaptureCamera.Game,
    val ui: Boolean = true,
)

/** Where a replay's recorded camera was at the replayed time ([CaptureCamera.Replay]). */
fun interface ReplayCameraSource {
    /** Fills the [lens] settings and the world [position] and [rotation]; false when no camera was recorded. */
    fun aim(lens: CameraComponent, position: Vector3f, rotation: Quaternionf): Boolean
}

/** The camera a capture draws from. Angles are in degrees, as on a camera entity's rotation (X pitch, Y yaw). */
sealed interface CaptureCamera {

    /** The camera the game renders with this frame (the scene's active game camera). */
    data object Game : CaptureCamera

    /** An entity with a [CameraComponent]: its lens settings, its world position and rotation. */
    data class Entity(val gameObject: GameObject) : CaptureCamera {
        init {
            require(gameObject.getComponent<CameraComponent>() != null) { "${gameObject.name} has no camera component" }
        }
    }

    /**
     * The camera recorded in the replay being played (`CameraTrack` is the [source]), whatever camera the Replay screen
     * shows; the active game camera where nothing was recorded. [Game] films through the Replay screen's camera.
     */
    data class Replay(val source: ReplayCameraSource) : CaptureCamera

    /**
     * A free camera for overviews. [pitch] above 0 looks down; [yaw] 0 looks along -Z and grows toward +X.
     * [fov] is the vertical field of view.
     */
    data class Free(
        val position: Vector3f,
        val yaw: Float = 0f,
        val pitch: Float = 0f,
        val fov: Float = DEFAULT_FOV,
        val nearPlane: Float = 0.1f,
        val farPlane: Float = 1000f,
    ) : CaptureCamera {
        init {
            require(fov > 0f && fov < 180f) { "fov must be between 0 and 180 degrees, was $fov" }
            require(nearPlane > 0f && farPlane > nearPlane) { "need 0 < near < far, was $nearPlane, $farPlane" }
        }

        companion object {
            const val DEFAULT_FOV = 60f

            /** At [position], looking at [target] (which must be elsewhere). */
            fun lookingAt(position: Vector3f, target: Vector3f, fov: Float = DEFAULT_FOV): Free {
                require(position.distanceSquared(target) > 1e-8f) { "the camera cannot look at its own position" }
                // Transform.lookAt uses the camera's angle convention
                val aim = Transform(translation = Vector3f(position)).apply { lookAt(target) }
                return Free(Vector3f(position), yaw = aim.rotation.y, pitch = aim.rotation.x, fov = fov)
            }
        }
    }
}
