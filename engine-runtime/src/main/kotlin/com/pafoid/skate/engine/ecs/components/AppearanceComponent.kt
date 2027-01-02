package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector4f

@Serializable
class AppearanceComponent(
    var skinMaterial: String = "",
    @Contextual val skinTint: Vector4f = Vector4f(1f),
    /** More materials that take [skinTint]; tattoos go on [skinMaterial] only. */
    val alsoTinted: MutableList<String> = mutableListOf(),
    /** Later tattoos are drawn over earlier ones. */
    val tattoos: MutableList<String> = mutableListOf(),
) : Component()
