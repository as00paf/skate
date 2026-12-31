package com.pafoid.skate.engine.gameplay

import kotlinx.serialization.Serializable

@Serializable
data class LookTuning(
    /** Degrees per [STICK_SECONDS] at full stick deflection, whatever the frame rate. */
    val stickSensitivity: Float = 2.0f,
    /** Degrees per cursor unit while the cursor is captured. */
    val mouseSensitivity: Float = 0.1f,
) {
    companion object {
        /** One frame at 60 fps: the unit of the saved [stickSensitivity] values. */
        const val STICK_SECONDS = 1f / 60f
    }
}
