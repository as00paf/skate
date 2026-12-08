package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.render.DrawDistance
import com.pafoid.skate.editor.events.OceanAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent

/** Runs the ocean inspector's requests (EDT-163) as undoable commands. */
class OceanActionHandler(
    eventSystem: EventSystem,
    private val undoRedoManager: UndoRedoManager,
    private val sceneManager: SceneManager,
    /** The editor's viewport camera, raised with the scene's so the sea shows past 1 km while editing. */
    private val viewportCamera: () -> CameraComponent?,
) {
    init {
        eventSystem.subscribe<OceanAction.RaiseDrawDistance> {
            val scene = sceneManager.currentScene
            val command = DrawDistance.raise(listOf(DrawDistance.sceneCamera(scene), viewportCamera())) ?: return@subscribe
            undoRedoManager.executeCommand(command)
            if (command.cameras.any { it.gameObject != null }) scene?.isDirty = true
        }
    }
}
