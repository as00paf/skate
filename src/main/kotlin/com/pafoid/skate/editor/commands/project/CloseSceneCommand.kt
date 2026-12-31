package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager

class CloseSceneCommand(
    private val scene: Scene,
    private val sceneManager: SceneManager
) : Command, DropsRedo {
    override val opKind: OpKind get() = OpKind.FILE

    override fun execute() {
        sceneManager.closeScene(scene)
    }

    override fun undo() {
        sceneManager.openScene(scene)
    }

    override fun getTargetName(): String = scene.name
}
