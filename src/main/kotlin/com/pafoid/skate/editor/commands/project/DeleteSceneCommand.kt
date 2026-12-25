package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.DropsRedo
import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager

class DeleteSceneCommand(
    private val scene: Scene,
    private val projectManager: ProjectManager,
    private val sceneManager: SceneManager,
    private val logger: LoggerService
) : ExecuteOnlyCommand, DropsRedo {

    override fun execute() {
        projectManager.currentProject?.let {
            if (scene.prefabSource != null) {
                sceneManager.closeScene(scene)
                return@let
            }
            val file = scene.sourceFile
            sceneManager.flushSaves()
            sceneManager.deleteScene(scene)
            if (file != null) projectManager.changeSceneList { ProjectSceneList.remove(it, file) }
        }

        logger.logEditor("Deleted scene: ${scene.name}")
    }

    override fun undo() {
        projectManager.currentProject?.let { project ->
            sceneManager.saveScene(scene, ProjectSceneList.sceneFile(project, scene.name).parent)
        }
    }

    override fun getDisplayName(): String = "Delete Scene"
    override fun getTargetName(): String? = scene.name
}
