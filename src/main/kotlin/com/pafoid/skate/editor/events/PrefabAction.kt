package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.events.Event

/** Prefab instance inspector edits (ECS-28), turned into undoable commands by PrefabActionHandler. */
sealed class PrefabAction(eventName: String) : Event(eventName) {
    /** Sets the property [key] of [instance] back to its value in [asset]. */
    data class RevertOverride(val instance: GameObject, val key: String, val asset: PrefabAsset) : PrefabAction("prefab.revert_override")
}
