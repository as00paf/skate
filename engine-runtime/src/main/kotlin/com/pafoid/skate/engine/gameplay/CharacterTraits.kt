package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.ecs.GameObject

/** Data only; a system does the writing. The Animator lists [animationParameters] under "Written by the character". */
interface WritesAnimationParameters {
    val animationParameters: List<ParameterDef>
}

/** A rider whose stance picks the hand that carries its mount. */
interface CarriesByStance {
    val carrySide: CarrySide
}

interface ProvidesSkeletonConfig {
    /** Blank = built-in humanoid. */
    val skeletonConfig: String
}

/** Lets the engine put a game's character in a bail and reset it without knowing the game's state components. */
interface RespawnParticipant {
    /** Seconds before it may respawn (0: when `respawnDelay` allows). Characters the participant does not drive return 0. */
    fun bail(character: GameObject): Float = 0f

    fun respawned(character: GameObject) {}
}
