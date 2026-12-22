package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraFov
import com.pafoid.skate.engine.ecs.components.FovAxis
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * The camera a capture renders with. Projection and view use the same math as `CameraManager`, so a capture from a
 * camera entity matches the frame the game draws from it. Reused every frame: allocates nothing.
 */
internal class CaptureCameraRig {
    val camera = CameraComponent()
    val transform = Transform()

    private val position = Vector3f()
    private val rotation = Quaternionf()

    /**
     * Fills [camera] and [transform] for [view] at [width] x [height]. False for [CaptureCamera.Game] and a replay with
     * no recorded camera: the active camera is kept, see [fitActive].
     */
    fun aim(view: CaptureCamera, width: Int, height: Int): Boolean {
        val recorded = view is CaptureCamera.Replay && view.source.aim(camera, position, rotation)
        if (view == CaptureCamera.Game || (view is CaptureCamera.Replay && !recorded)) return false
        when (view) {
            CaptureCamera.Game -> Unit
            is CaptureCamera.Entity -> {
                val lens = checkNotNull(view.gameObject.getComponent<CameraComponent>()) { "${view.gameObject.name} has no camera component" }
                val source = checkNotNull(view.gameObject.getComponent<Transform>()) { "${view.gameObject.name} has no transform" }
                camera.isOrthographic = lens.isOrthographic
                camera.fov = lens.fov
                camera.nearPlane = lens.nearPlane
                camera.farPlane = lens.farPlane
                camera.zoom = lens.zoom
                camera.fovAxis = lens.fovAxis
                camera.referenceAspect = lens.referenceAspect
                camera.orthoSize = lens.orthoSize
                transform.setOrientation(source.orientation)
                transform.translation.set(source.worldMatrix.getTranslation(position))
                transform.worldMatrix.set(source.worldMatrix)
            }
            is CaptureCamera.Replay -> {
                transform.setOrientation(rotation)
                transform.translation.set(position)
                transform.worldMatrix.translationRotate(position, rotation)
            }
            is CaptureCamera.Free -> {
                camera.isOrthographic = false
                camera.fov = view.fov
                camera.nearPlane = view.nearPlane
                camera.farPlane = view.farPlane
                camera.zoom = 1f
                camera.fovAxis = FovAxis.VERTICAL
                transform.setEulerDegrees(view.pitch, view.yaw, 0f)
                transform.translation.set(view.position)
                transform.worldMatrix.translation(view.position)
            }
        }
        camera.viewportWidth = width
        camera.viewportHeight = height
        updateMatrices(camera, transform)
        return true
    }

    /** Gives the game's [active] camera the frame's aspect when it does not have it yet (a camera switched in after a resize). */
    fun fitActive(active: CameraComponent, width: Int, height: Int) {
        if (active.viewportWidth == width && active.viewportHeight == height) return
        active.viewportWidth = width
        active.viewportHeight = height
        updateProjection(active)
    }

    private fun updateMatrices(camera: CameraComponent, transform: Transform) {
        updateProjection(camera)
        transform.worldMatrix.getTranslation(position)
        with(camera) {
            view.rotation(transform.orientation)
                .translate(-position.x, -position.y, -position.z)
            view.invert(inverseView)
            // Flattened onto the ground, as CameraManager does
            inverseView.transformDirection(camForward.set(0f, 0f, -1f)).also { it.y = 0f }.normalize()
            inverseView.transformDirection(camRight.set(1f, 0f, 0f)).also { it.y = 0f }.normalize()
        }
    }

    private fun updateProjection(camera: CameraComponent) = with(camera) {
        CameraFov.projection(this, projection)
        projection.invert(inverseProjection)
    }
}
