package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/**
 * Its [InteractableComponent]'s radius is the reach. The object disappears once all of it fits; what does not fit
 * stays.
 */
@Serializable
class PickupComponent(
    var itemId: String = "",
    var count: Int = 1,
    var autoPickup: Boolean = false,
) : Component()
