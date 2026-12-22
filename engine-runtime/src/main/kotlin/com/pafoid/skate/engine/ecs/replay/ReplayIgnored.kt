package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.Serializable

/**
 * Leaves an object and everything under it out of replays: no track records it, and replay mode never moves, hides
 * or restores it. For helpers that never show in the game (spawn points, camera spot markers, debug objects).
 */
@Serializable
class ReplayIgnored : Component()

/** True when this object carries [ReplayIgnored]; its children are then left out with it. */
val GameObject.isReplayIgnored: Boolean get() = getComponent<ReplayIgnored>() != null
