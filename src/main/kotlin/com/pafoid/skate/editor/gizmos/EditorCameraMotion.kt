package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.utils.CameraMotion

object EditorCameraMotion {
    const val MAX_DT = CameraMotion.MAX_DT

    const val FLY_SPEED = 6f

    const val RESET_SHARPNESS = 8f

    const val RESET_EPSILON = 0.01f

    fun clampDt(dt: Float): Float = CameraMotion.clampDt(dt)

    fun step(speed: Float, dt: Float): Float = CameraMotion.step(speed, dt)

    fun smoothing(sharpness: Float, dt: Float): Float = CameraMotion.smoothing(sharpness, dt)
}
