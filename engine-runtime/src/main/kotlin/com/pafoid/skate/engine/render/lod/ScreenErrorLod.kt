package com.pafoid.skate.engine.render.lod

import com.pafoid.skate.engine.ecs.components.CameraComponent
import kotlin.math.tan

/**
 * A level with geometric error `e` metres seen at distance `d` covers `e × projectionScale / d` pixels. The coarsest
 * level within [maxPixelError] wins.
 */
object ScreenErrorLod {
    /** Pixels per metre at one metre: `viewportHeight / (2 tan(fovY / 2))`. */
    fun projectionScale(viewportHeight: Int, fovYDegrees: Float): Float =
        viewportHeight / (2f * tan(Math.toRadians(fovYDegrees / 2.0)).toFloat())

    /** [camera]'s scale from the FOV its projection uses (aspect axis and zoom included), not the authored `fov`. */
    fun projectionScale(camera: CameraComponent): Float =
        projectionScale(camera.viewportHeight.coerceAtLeast(1), camera.verticalFovDegrees)

    fun pixelError(error: Float, distance: Float, projectionScale: Float): Float =
        error * projectionScale / distance.coerceAtLeast(MIN_DISTANCE)

    /** [errors] are finest first, increasing. Level 0 is always allowed. */
    fun select(errors: FloatArray, distance: Float, projectionScale: Float, maxPixelError: Float): Int {
        var level = 0
        for (i in 1 until errors.size) {
            if (pixelError(errors[i], distance, projectionScale) <= maxPixelError) level = i else break
        }
        return level
    }

    private const val MIN_DISTANCE = 1e-3f
}
