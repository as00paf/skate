package com.pafoid.skate.engine.gameplay

import kotlinx.serialization.Serializable

/** What a player does on PHY-16's `WaterEntered` (GPL-32). */
@Serializable
enum class WaterResponse {
    /** Water does nothing to the character. */
    NONE,

    /** The character bails (each `RespawnParticipant.bail`) and respawns once the bail is over. */
    BAIL,

    /** The character swims (GPL-29): its `SwimComponent` takes over once it is deep enough. */
    SWIM,
}
