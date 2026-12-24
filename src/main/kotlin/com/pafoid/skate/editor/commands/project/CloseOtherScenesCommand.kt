package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager

class CloseOtherScenesCommand(
    private val scene: Scene,
    private val sceneManager: SceneManager,
) : ExecuteOnlyCommand, DropsRedo {

    private var otherScenes: List<Scene>? = null

    override fun execute() {
        otherScenes = sceneManager.openScenes.filter { it != scene }
        sceneManager.closeOtherScenes(scene)
    }

    override fun undo() {
        sceneManager.closeScene(scene)
        sceneManager.openScenes(otherScenes.orEmpty())
    }

    override fun getDisplayName(): String = "Close Other Scenes"
    override fun getTargetName(): String = scene.name
}
