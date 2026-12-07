package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.objects.ApplyPrefabOverridesCommand
import com.pafoid.skate.editor.commands.objects.RevertPrefabOverrideCommand
import com.pafoid.skate.editor.events.PrefabAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.prefab.PrefabService

/**
 * Runs the prefab instance inspector's actions (ECS-28 Revert, ECS-23 Apply and Revert all) as undoable commands, and
 * opens `.prefab` files in a prefab stage (ECS-23).
 */
class PrefabActionHandler(eventSystem: EventSystem, undoRedoManager: UndoRedoManager, serializer: Serializer, sceneManager: SceneManager) {
    private val service = PrefabService(serializer)
    private val store = PrefabStore(serializer)

    init {
        eventSystem.subscribe<PrefabAction.RevertOverride> { event ->
            val command = RevertPrefabOverrideCommand(event.instance, event.key, event.asset, service, sceneManager::resolveReferences)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<PrefabAction.RevertAll> { event ->
            val keys = service.liveOverrides(event.instance, event.asset).keys.toList()
            if (keys.isNotEmpty()) {
                undoRedoManager.executeCommand(
                    RevertPrefabOverrideCommand(event.instance, keys, event.asset, service, sceneManager::resolveReferences)
                )
            }
        }
        eventSystem.subscribe<PrefabAction.ApplyOverrides> { event ->
            val command = ApplyPrefabOverridesCommand(event.instance, event.keys, event.asset, service, store, sceneManager)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<PrefabAction.OpenEditScene> { event -> sceneManager.openPrefab(event.file) }
    }
}
