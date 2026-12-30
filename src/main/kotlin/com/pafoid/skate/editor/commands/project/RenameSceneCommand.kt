package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.KeepsSceneData
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.commands.WritesSceneFile
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.project.Project
import java.io.File

class RenameSceneCommand(
    private val scene: Scene,
    private val newName: String,
    private val projectManager: ProjectManager,
    private val sceneManager: SceneManager,
    private val eventSystem: EventSystem,
) : KeepsSceneData, ReportsFailure, WritesSceneFile {
    override val errorTitleKey = "error.rename_scene.title"

    private val oldName = scene.name
    private var fileBefore: File? = null
    private var failure: String? = null
    private var undoFailure: String? = null

    override val writtenScene: Scene? get() = scene.takeIf { isOpen }

    private val isOpen get() = scene in sceneManager.openScenes

    override fun execute() {
        val project = projectManager.currentProject
        fileBefore = scene.sourceFile
        val target = project?.let { File(folderIn(it), "$newName.scene") }
        failure = rename(oldName, newName, target)
        if (failure == null && isOpen && target != null) projectManager.relist(fileBefore, target)
    }

    override fun undo() {
        val project = projectManager.currentProject
        val renamed = scene.sourceFile
        val target = project?.let { fileBefore ?: File(folderIn(it), "$oldName.scene") }
        undoFailure = rename(newName, oldName, target)
        if (undoFailure == null && isOpen && target != null) projectManager.relist(renamed, target)
    }

    private fun folderIn(project: Project): File =
        scene.sourceFile?.parentFile ?: ProjectSceneList.sceneFile(project, oldName).parentFile

    private fun rename(from: String, to: String, target: File?): String? {
        val failed = if (target != null && scene in sceneManager.openScenes) renameFile(to, target) else null
        if (failed != null) return failed
        scene.name = to
        eventSystem.publish(SceneAction.Renamed(scene, from, to))
        return null
    }

    private fun renameFile(to: String, target: File): String? {
        sceneManager.flushSaves()
        val current = scene.sourceFile?.takeIf { it != target.absoluteFile.normalize() && it.exists() }
        val failed = when {
            sceneManager.isTaken(target, scene) -> "${target.path} already exists: choose another name"
            current != null && !SceneFileMoves.moveFile(current, target, projectManager.assetRegistry()) ->
                "Could not move ${current.path} to ${target.path}"
            else -> null
        }
        if (failed == null) {
            sceneManager.renameScene(scene, to, target)
            sceneManager.flushSaves()
        }
        return failed
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun undoFailure(): String? = undoFailure

    override fun getDisplayName(): String = "Rename Scene"
    override fun getTargetName(): String? = newName
}

private fun ProjectManager.relist(from: File?, target: File) = changeSceneList {
    val projectDir = it.getProjectDirectory().absoluteFile.normalize()
    val inProject = target.absoluteFile.normalize().startsWith(projectDir)
    if (from == null) {
        ProjectSceneList.add(it, target)
    } else if (inProject || ProjectSceneList.lists(it, from)) {
        ProjectSceneList.replace(it, from, target)
    }
}
