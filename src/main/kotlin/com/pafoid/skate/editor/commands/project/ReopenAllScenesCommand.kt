package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CommandCategory
import com.pafoid.skate.editor.commands.KeepsSceneData
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager

class ReopenAllScenesCommand(
    private val sceneManager: SceneManager,
    private val scenes: List<Scene>,
) : Command, KeepsSceneData {

    private var reopenedScenes: List<Scene>? = null

    override fun execute() {
        reopenedScenes = scenes
        sceneManager.openScenes(scenes)
    }

    override fun undo() {
        sceneManager.closeAllScenes()
    }

    override fun getDisplayName(): String = "Reopen all scenes requested"

    override fun getTargetName(): String? = null

    override fun getCategory(): CommandCategory = CommandCategory.UNDOABLE
}