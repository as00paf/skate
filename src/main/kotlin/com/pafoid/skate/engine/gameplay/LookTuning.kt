package com.pafoid.skate.engine.gameplay

import kotlinx.serialization.Serializable

@Serializable
data class LookTuning(
    /** Degrees per frame at full stick deflection. */
    val stickSensitivity: Float = 2.0f,
    /** Degrees per cursor unit while the cursor is captured. */
    val mouseSensitivity: Float = 0.1f,
)
