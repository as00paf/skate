package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.events.Event
import java.io.File

sealed class PrefabAction(eventName: String) : Event(eventName) {
    data class RevertOverride(val instance: GameObject, val key: String, val asset: PrefabAsset) : PrefabAction("prefab.revert_override")

    data class RevertAll(val instance: GameObject, val asset: PrefabAsset) : PrefabAction("prefab.revert_all")

    data class ApplyOverrides(val instance: GameObject, val keys: List<String>, val asset: PrefabAsset) : PrefabAction("prefab.apply_overrides")

    data class OpenEditScene(val file: File) : PrefabAction("prefab.open_edit_scene")
}
