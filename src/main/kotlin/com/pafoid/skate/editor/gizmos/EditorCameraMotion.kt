package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.utils.CameraMotion

object EditorCameraMotion {
    /** Longest frame time applied in one step, so a hitch (loading, breakpoint) cannot fling the camera. */
    const val MAX_DT = CameraMotion.MAX_DT

    /** WASD / up-down fly speed, world units per second. */
    const val FLY_SPEED = 6f

    /** How fast the reset-view transition converges, per second (larger = snappier). */
    const val RESET_SHARPNESS = 8f

    const val RESET_EPSILON = 0.01f

    /** [dt] limited to [0, [MAX_DT]]; negative or non-finite frame times move nothing. */
    fun clampDt(dt: Float): Float = CameraMotion.clampDt(dt)

    fun step(speed: Float, dt: Float): Float = CameraMotion.step(speed, dt)

    /**
     * Fraction of the remaining distance to cover this frame when approaching a target exponentially at [sharpness] per
     * second.
     */
    fun smoothing(sharpness: Float, dt: Float): Float = CameraMotion.smoothing(sharpness, dt)
}
