package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.events.Event
import java.io.File

/** Prefab instance inspector edits (ECS-28, ECS-23), turned into undoable commands by PrefabActionHandler. */
sealed class PrefabAction(eventName: String) : Event(eventName) {
    /** Sets the property [key] of [instance] back to its value in [asset]. */
    data class RevertOverride(val instance: GameObject, val key: String, val asset: PrefabAsset) : PrefabAction("prefab.revert_override")

    /** Sets every property of [instance] it overrides back to its value in [asset] (one undo step). */
    data class RevertAll(val instance: GameObject, val asset: PrefabAsset) : PrefabAction("prefab.revert_all")

    /** Writes [instance]'s values for [keys] into its prefab [asset] and updates every open instance. */
    data class ApplyOverrides(val instance: GameObject, val keys: List<String>, val asset: PrefabAsset) : PrefabAction("prefab.apply_overrides")

    /** Opens the `.prefab` [file] in a prefab stage (double-click in the Project window). */
    data class OpenEditScene(val file: File) : PrefabAction("prefab.open_edit_scene")
}
