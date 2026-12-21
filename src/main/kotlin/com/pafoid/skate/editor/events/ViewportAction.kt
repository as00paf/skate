package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.events.Event
import org.joml.Vector3f

sealed class ViewportAction(eventName: String) : Event(eventName) {
    data class AddComponent(val gameObject: GameObject, val create: () -> Component) : ViewportAction("viewport.add_component")
    data class RemoveComponent(val component: Component) :
        ViewportAction("viewport.remove_component")
    data class Duplicate(val gameObject: GameObject) : ViewportAction("viewport.duplicate")
    data class Delete(val gameObject: GameObject, val scene: Scene, val confirm: Boolean = true) : ViewportAction("viewport.delete")
    data class DeleteConfirmed(val gameObjects: List<GameObject>, val scene: Scene) : ViewportAction("viewport.delete_confirmed") {
        constructor(gameObject: GameObject, scene: Scene) : this(listOf(gameObject), scene)
    }
    data class RenameGameObject(val gameObject: GameObject, val newName: String) : ViewportAction("viewport.rename_gameobject")
    data class Reparent(val child: GameObject, val newParent: GameObject) : ViewportAction("viewport.reparent")
    data class SetGameObjectEnabled(val gameObject: GameObject, val enabled: Boolean) : ViewportAction("viewport.set_gameobject_enabled")
    data class ToggleVisibility(val gameObject: GameObject, val visible: Boolean) : ViewportAction("viewport.toggle_visibility")
    data class ToggleLock(val gameObject: GameObject, val locked: Boolean) : ViewportAction("viewport.toggle_lock")

    data class SetComponentEnabled(val component: Component, val enabled: Boolean) :
        ViewportAction("viewport.set_component_enabled")

    data class StartRename(val gameObject: GameObject) : ViewportAction("viewport.start_rename")

    data class SpawnPrefab(
        val prefabType: PrefabType,
        val position: Vector3f? = null,
        val material: MaterialType? = null,
    ) : ViewportAction("viewport.spawn_prefab")

    data class DropTexture(val texturePath: String, val targetObject: GameObject? = null, val dropPosition: Vector3f? = null) : ViewportAction("viewport.drop_texture")
    data class DropSound(val soundPath: String, val targetObject: GameObject) : ViewportAction("viewport.drop_sound")
    data class DropModel(val modelPath: String, val dropPosition: Vector3f? = null) : ViewportAction("viewport.drop_model")
    data class ApplyAnimation(val animation: Animation, val targetObject: GameObject) :
        ViewportAction("viewport.apply_animation")

    data class ResetTransform(val gameObject: GameObject) : ViewportAction("viewport.reset_transform")

    data class TabSelected(val scene: Scene) : ViewportAction("scene.action.tab_selected")

    data class CutClipboard(val gameObject: GameObject) : ViewportAction("viewport.cut_clipboard")
    data class CopyClipboard(val gameObject: GameObject) : ViewportAction("viewport.copy_clipboard")
    data class PasteClipboard(val parent: GameObject? = null) : ViewportAction("viewport.paste_clipboard")

    data class GameObjectSelected(val gameObject: GameObject) : ViewportAction("editor.gameobject_selected")
    data class MultiSelectionChanged(val selectedObjects: List<GameObject>) : ViewportAction("editor.multi_selection_changed")
    data object SelectionCleared : ViewportAction("editor.selection_cleared")
}
