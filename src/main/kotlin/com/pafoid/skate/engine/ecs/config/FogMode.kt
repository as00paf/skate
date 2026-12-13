package com.pafoid.skate.engine.ecs.config

/** See `shaders/fog.glsl`. */
enum class FogMode {
    /** From none at `fogStart` to full at `fogEnd`. */
    LINEAR,

    /** 1 - e^(-density * d). */
    EXP,

    /** 1 - e^(-(density * d)^2): clear near the camera, then thickens quickly. */
    EXP2,
}
