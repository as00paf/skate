package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector4f

/**
 * How a character's own body looks (GPL-24 §6.5); `AppearanceSystem` applies it to the character's `RenderComponent`
 * as a per-material override, and shows again what it changed when the component is removed. What the character
 * wears comes from its `EquipmentComponent`; its skeleton config from its skater state or behavior (GPL-40e).
 */
@Serializable
class AppearanceComponent(
    /** Name of the body material that is skin (the material name in the model file, e.g. `Ch06_body`). */
    var skinMaterial: String = "",
    /** Multiplied into the skin material's base colour (skin tone); white keeps the model's own. */
    @Contextual val skinTint: Vector4f = Vector4f(1f),
    /**
     * Tattoo files (`*.tattoo.json`, GPL-28), in order: a later one is drawn over an earlier one. They are baked into
     * a texture for this character whenever the list changes.
     */
    val tattoos: MutableList<String> = mutableListOf(),
) : Component()
