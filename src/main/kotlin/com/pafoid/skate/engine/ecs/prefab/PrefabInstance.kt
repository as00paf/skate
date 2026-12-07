package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Marks the root of a prefab instance. [overrides] holds only the properties changed on the instance;
 * every other property follows the prefab. Keys are built by [PrefabOverrideKey].
 */
@Serializable
class PrefabInstance(
    var prefabId: String = "",
    val overrides: MutableMap<String, JsonElement> = mutableMapOf(),
    /**
     * [PrefabAsset.hash] of the template [overrides] were last captured against (ECS-23). A scene opening with a
     * different hash rebuilds the instance from the current prefab; null (saved before ECS-23) means "in sync".
     */
    var templateHash: String? = null,
) : Component()
