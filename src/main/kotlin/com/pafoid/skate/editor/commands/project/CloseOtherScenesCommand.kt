package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager

class CloseOtherScenesCommand(
    private val scene: Scene,
    private val sceneManager: SceneManager,
) : Command, DropsRedo {
    override val opKind: OpKind get() = OpKind.FILE

    private var otherScenes: List<Scene>? = null

    override fun execute() {
        otherScenes = sceneManager.openScenes.filter { it != scene }
        sceneManager.closeOtherScenes(scene)
    }

    override fun undo() {
        sceneManager.closeScene(scene)
        sceneManager.openScenes(otherScenes.orEmpty())
    }

    override fun getTargetName(): String = scene.name
}
