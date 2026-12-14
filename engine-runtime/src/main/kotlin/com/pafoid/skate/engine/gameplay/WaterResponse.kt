package com.pafoid.skate.engine.gameplay

import kotlinx.serialization.Serializable

/** What a player does on `WaterEntered`. */
@Serializable
enum class WaterResponse {
    NONE,

    BAIL,

    /** Its `SwimComponent` takes over once it is deep enough. */
    SWIM,
}
