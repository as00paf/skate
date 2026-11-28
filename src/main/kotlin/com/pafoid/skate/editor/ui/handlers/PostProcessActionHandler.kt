package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.render.SetPostProcessDefaultsCommand
import com.pafoid.skate.editor.commands.render.SetScenePostProcessCommand
import com.pafoid.skate.editor.events.PostProcessAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.render.post.PostProcessConfig

/** Runs the Post-Processing window's and inspector's edits (REN-45) as undoable commands. */
class PostProcessActionHandler(
    eventSystem: EventSystem,
    private val undoRedoManager: UndoRedoManager,
    private val config: PostProcessConfig = PostProcessConfig.shared,
) {
    init {
        eventSystem.subscribe<PostProcessAction.SetDefaults> { event ->
            val command = SetPostProcessDefaultsCommand(config, event.before, event.after)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<PostProcessAction.SetScene> { event ->
            val command = SetScenePostProcessCommand(event.scene, event.before, event.after)
            if (command.isNoOp) return@subscribe
            undoRedoManager.executeCommand(command)
            event.scene.isDirty = true
        }
    }
}
