package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

@Serializable
class InteractableComponent(
    var actionId: String = "pickup",
    var promptKey: String = "",
    /** Reach in metres. */
    var radius: Float = 1.5f,
    var requiresItem: String = "",
) : Component()
