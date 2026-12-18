package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f
import org.joml.Vector3f

@Serializable
data class CameraComponent(
    var isOrthographic: Boolean = false,
    /** Vertical field of view in degrees at [referenceAspect] (at every aspect with [FovAxis.VERTICAL]). */
    var fov: Float = 45f,
    /** Near clip distance in metres. */
    var nearPlane: Float = 0.1f,
    /** Far clip distance in metres. */
    var farPlane: Float = 1000f,
    var zoom: Float = 1.0f,
    var isDefault: Boolean = false,
    /** Which axis keeps [fov] / [orthoSize] when the screen's aspect differs from [referenceAspect]. */
    var fovAxis: FovAxis = FovAxis.VERTICAL,
    /** The aspect (width / height) [fov] and [orthoSize] are authored for. */
    var referenceAspect: Float = CameraFov.DEFAULT_REFERENCE_ASPECT,
    /** Orthographic: half the visible height in world units at [referenceAspect], before [zoom]. */
    var orthoSize: Float = CameraFov.DEFAULT_ORTHO_SIZE,
) : Component() {

    /** Perspective: the vertical FOV in degrees at the current [aspectRatio], [zoom] included. */
    val verticalFovDegrees: Float get() = CameraFov.verticalFov(fov * zoom, fovAxis, aspectRatio, referenceAspect)

    /** Perspective: [verticalFovDegrees] in radians, what the projection uses. */
    val verticalFovRadians: Float get() = Math.toRadians(verticalFovDegrees.toDouble()).toFloat()

    /** Orthographic: half the visible height in world units at the current [aspectRatio], [zoom] included. */
    val orthoHalfHeight: Float
        get() = CameraFov.orthoHalfHeight(orthoSize, fovAxis, aspectRatio, referenceAspect) * zoom

    /** Orthographic: half the visible width in world units at the current [aspectRatio], [zoom] included. */
    val orthoHalfWidth: Float get() = orthoHalfHeight * aspectRatio

    @Transient
    var viewportWidth: Int = 1920
        set(value) {
            field = value
            updateAspectRatio()
        }

    @Transient
    var viewportHeight: Int = 1080
        set(value) {
            field = value
            updateAspectRatio()
        }

    @Transient
    var aspectRatio: Float = 16f / 9f

    @Transient
    val camForward = Vector3f(0f, 0f, -1f)
    @Transient
    val camRight = Vector3f(1f, 0f, 0f)
    @Transient
    val projection = Matrix4f()
    @Transient
    val inverseProjection = Matrix4f()
    @Transient
    val view = Matrix4f()
    @Transient
    val inverseView = Matrix4f()

    private fun updateAspectRatio() {
        aspectRatio = if (viewportHeight > 0) {
            viewportWidth.toFloat() / viewportHeight.toFloat()
        } else {
            16f / 9f // Fallback to 16:9 if height is 0
        }
    }

    companion object {
        /** A camera the editor creates (Add Component, Create Camera, a new scene): FIT at 16:9. */
        fun editorDefault(isDefault: Boolean = false): CameraComponent =
            CameraComponent(isDefault = isDefault, fovAxis = FovAxis.FIT)
    }
}
