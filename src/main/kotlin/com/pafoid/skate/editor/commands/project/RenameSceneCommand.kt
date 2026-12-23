package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsSceneData
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.events.SceneAction
import java.io.File

/**
 * Renames [scene] and its file in the project's scenes folder: the scene is written under [newName], the old file is
 * removed and the project's scene list (and default scene) point to the new file. Undo renames it back.
 */
class RenameSceneCommand(
    private val scene: Scene,
    private val newName: String,
    private val oldName: String,
    private val projectManager: ProjectManager,
    private val sceneManager: SceneManager,
    private val eventSystem: EventSystem
) : Command, KeepsSceneData {

    private var listBefore: ProjectSceneList.State? = null

    override fun execute() {
        val project = projectManager.currentProject
        listBefore = project?.let { ProjectSceneList.State.of(it) }
        rename(oldName, newName)
        if (project != null) {
            val from = ProjectSceneList.sceneFile(project, oldName)
            ProjectSceneList.replace(project, from, ProjectSceneList.sceneFile(project, newName))
        }
    }

    override fun undo() {
        rename(newName, oldName)
        projectManager.currentProject?.let { listBefore?.restore(it) }
    }

    private fun rename(from: String, to: String) {
        val project = projectManager.currentProject
        if (project != null && sceneManager.openScenes.contains(scene)) {
            val oldFile = ProjectSceneList.sceneFile(project, from)
            sceneManager.renameScene(scene, to, oldFile.parent)
            // A pending write of the old file would bring it back after the delete.
            sceneManager.flushSaves()
            if (!File(oldFile.parentFile, "$to.scene").equals(oldFile)) oldFile.delete()
        } else {
            scene.name = to
        }
        eventSystem.publish(SceneAction.Renamed(scene, from, to))
    }

    override fun getDisplayName(): String = "Rename Scene"
    override fun getTargetName(): String? = newName
}