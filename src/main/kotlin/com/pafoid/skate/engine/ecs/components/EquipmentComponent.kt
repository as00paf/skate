package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.items.ItemStack
import kotlinx.serialization.Serializable

/** Slot ids come from the character's skeleton config, so they are strings, not an enum. */
@Serializable
class EquipmentComponent(
    val equipped: MutableMap<String, ItemStack> = linkedMapOf(),
) : Component()
