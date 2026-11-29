package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.ecs.GameObject

/**
 * A character component that writes per-frame values to its animation controller (GPL-31, GPL-40e): the Animator
 * window offers [animationParameters] under "Written by the character". Data only; the writing is done by a system.
 */
interface WritesAnimationParameters {
    val animationParameters: List<ParameterDef>
}

/** A character component that names the `*.skeleton.json` with the character's sockets and equip slots (GPL-24). */
interface ProvidesSkeletonConfig {
    /** Blank = built-in humanoid. */
    val skeletonConfig: String
}

/**
 * A game system that takes part in water bails and respawns (GPL-40e), registered with `RespawnSystem.addParticipant`.
 * The engine does not know the game's state components; this lets a game put its character in a fall and reset it.
 */
interface RespawnParticipant {
    /**
     * [character] starts a bail; returns the seconds before it may respawn (0: as soon as the player's own
     * `respawnDelay` allows). Characters the participant does not drive return 0.
     */
    fun bail(character: GameObject): Float = 0f

    /** [character]'s body was just moved to its respawn point: clear speed and state. */
    fun respawned(character: GameObject) {}
}
