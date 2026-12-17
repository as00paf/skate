package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager

/** Deletes [scene]'s file in the project's scenes folder, closes it and takes it out of the project's scene list. */
class DeleteSceneCommand(
    private val scene: Scene,
    private val projectManager: ProjectManager,
    private val sceneManager: SceneManager,
    private val logger: LoggerService
) : ExecuteOnlyCommand {

    override fun execute() {
        projectManager.currentProject?.let { project ->
            // A prefab tab is not a scene file: closing it must not delete a scene of the same name.
            if (scene.prefabSource != null) {
                sceneManager.closeScene(scene)
                return@let
            }
            val file = ProjectSceneList.sceneFile(project, scene.name)
            // A pending write of this scene would bring the file back.
            sceneManager.flushSaves()
            sceneManager.deleteScene(file.parent, scene)
            if (ProjectSceneList.lists(project, file)) {
                ProjectSceneList.remove(project, file)
                projectManager.isProjectDirty = true
            }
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
