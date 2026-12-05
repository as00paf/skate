package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.WaterResponse
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Marks an object as player-driven. Holds no tuning: on foot the player walks with its `LocomotionComponent`, and a
 * game drives it with its own components and systems (the skater's Skate components). Owns the water policy and the
 * pending respawn of `RespawnSystem`.
 */
@Serializable
class PlayerController(
    /** What entering water does to this player (GPL-32): nothing, or bail then respawn. */
    var waterResponse: WaterResponse = WaterResponse.NONE,
    /** Minimum seconds between a water bail and the respawn (a game's own bail may last longer). */
    @Range(min = 0.0) var respawnDelay: Float = 0f,
) : Component() {

    /** Seconds left before a pending respawn (NaN: none); counted down by `RespawnSystem` (GPL-40d). */
    @Transient
    var respawnIn: Float = Float.NaN

    override fun reset() {
        respawnIn = Float.NaN
    }
}
