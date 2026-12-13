package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/** Runtime state lives in `ScriptRuntime`. */
@Serializable
class ScriptComponent(
    var path: String = "",
    val properties: MutableMap<String, String> = mutableMapOf(),
) : Component()
