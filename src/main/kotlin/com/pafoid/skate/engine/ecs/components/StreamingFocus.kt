package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/** The active camera is an implicit focus for the render rings; physics rings follow these components only. */
@Serializable
data class StreamingFocus(
    var physics: Boolean = true,
    @Range(min = 0.1, max = 10.0, step = 0.05)
    var radiusScale: Float = 1f,
    /** Higher focuses load first; one step is worth 100 m of distance (±1 km at the ends of the range). */
    @Range(min = -10.0, max = 10.0, step = 1.0)
    var priority: Int = 0,
) : Component()
