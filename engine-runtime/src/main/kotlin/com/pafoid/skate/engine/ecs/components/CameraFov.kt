package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable
import org.joml.Matrix4f
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.tan

/**
 * Which screen axis keeps a camera's field of view (perspective) or extent (orthographic) when the aspect ratio
 * changes. The authored value is always the one the camera has at its reference aspect, so switching the axis never
 * changes the framing at that aspect.
 */
@Serializable
enum class FovAxis {
    /** The vertical FOV is fixed: wider screens see more on the sides ("Hor+"), portrait ones see less. */
    VERTICAL,

    /** The horizontal FOV of the reference aspect is fixed: taller screens see more above and below ("Vert+"). */
    HORIZONTAL,

    /** At least the reference aspect's view on both axes: Hor+ on wider screens, Vert+ on narrower ones. */
    FIT,
}

/** Pure lens math shared by `CameraManager`, captures, shadows and the editor frustum gizmo. */
object CameraFov {
    const val DEFAULT_REFERENCE_ASPECT = 16f / 9f

    /** Half the visible height, in world units, that today's pixel-based ortho extent gives at 1080p. */
    const val DEFAULT_ORTHO_SIZE = 540f

    /**
     * The vertical FOV in degrees for a camera whose [fovDegrees] is its vertical FOV at [referenceAspect], seen at
     * [aspect] while keeping [axis].
     */
    fun verticalFov(
        fovDegrees: Float, axis: FovAxis, aspect: Float, referenceAspect: Float = DEFAULT_REFERENCE_ASPECT,
    ): Float {
        val ratio = safe(referenceAspect) / safe(aspect)
        val vertical = when (axis) {
            FovAxis.VERTICAL -> return fovDegrees
            FovAxis.HORIZONTAL -> ratio
            FovAxis.FIT -> max(ratio, 1f)
        }
        val halfTan = tan(Math.toRadians(fovDegrees / 2.0)) * vertical
        return Math.toDegrees(2.0 * atan(halfTan)).toFloat()
    }

    /**
     * Half the visible height in world units of an orthographic camera whose half height is [orthoSize] at
     * [referenceAspect], seen at [aspect] while keeping [axis].
     */
    fun orthoHalfHeight(
        orthoSize: Float, axis: FovAxis, aspect: Float, referenceAspect: Float = DEFAULT_REFERENCE_ASPECT,
    ): Float {
        val ratio = safe(referenceAspect) / safe(aspect)
        return when (axis) {
            FovAxis.VERTICAL -> orthoSize
            FovAxis.HORIZONTAL -> orthoSize * ratio
            FovAxis.FIT -> orthoSize * max(ratio, 1f)
        }
    }

    /** Writes [camera]'s projection for its current aspect, lens and zoom into [dest]. */
    fun projection(camera: CameraComponent, dest: Matrix4f): Matrix4f = with(camera) {
        dest.identity()
        if (isOrthographic) {
            val halfW = orthoHalfWidth
            val halfH = orthoHalfHeight
            dest.ortho(-halfW, halfW, -halfH, halfH, nearPlane, farPlane)
        } else {
            dest.perspective(verticalFovRadians, aspectRatio, nearPlane, farPlane)
        }
    }

    private fun safe(aspect: Float): Float = if (aspect > 0f && aspect.isFinite()) aspect else DEFAULT_REFERENCE_ASPECT
}
