package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.objects.RevertPrefabOverrideCommand
import com.pafoid.skate.editor.events.PrefabAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.prefab.PrefabService

/** Runs the prefab instance inspector's actions (ECS-28) as undoable commands. */
class PrefabActionHandler(eventSystem: EventSystem, undoRedoManager: UndoRedoManager, serializer: Serializer, sceneManager: SceneManager) {
    private val service = PrefabService(serializer)

    init {
        eventSystem.subscribe<PrefabAction.RevertOverride> { event ->
            val command = RevertPrefabOverrideCommand(event.instance, event.key, event.asset, service, sceneManager::resolveReferences)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
    }
}
