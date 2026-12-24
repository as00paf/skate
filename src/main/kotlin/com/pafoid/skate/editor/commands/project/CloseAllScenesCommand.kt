package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager

class CloseAllScenesCommand(
    private val sceneManager: SceneManager,
) : ExecuteOnlyCommand, DropsRedo {

    private var openedScenes: List<Scene>? = null

    override fun execute() {
        openedScenes = sceneManager.openScenes
        sceneManager.closeAllScenes()
    }

    override fun undo() {
        sceneManager.openScenes(openedScenes.orEmpty())
    }

    override fun getDisplayName(): String = "Close All Scenes"
    override fun getTargetName(): String? = null
}
