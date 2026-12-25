package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.terrain.TerrainSettingsSave
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager

class SaveSceneCommand(
    private val scene: Scene,
    private val projectManager: ProjectManager,
    private val sceneManager: SceneManager,
    private val terrainSave: TerrainSettingsSave = TerrainSettingsSave(),
) : ExecuteOnlyCommand, ReportsFailure {
    override val errorTitleKey = "error.save_scene.title"
    private var failure: String? = null

    override fun execute() {
        val project = projectManager.currentProject
        if (project == null) {
            failure = "No project is open."
            return
        }
        val dir = ProjectLayout.scenesDir(project.getProjectDirectory())
        val target = scene.prefabSource?.file ?: scene.saveFile(dir)
        if (scene.prefabSource == null && sceneManager.isTaken(target, scene)) {
            failure = "${target.path} already exists and is not the file of ${scene.name}: use Save As"
            return
        }
        val isNewFile = scene.sourceFile == null && scene.prefabSource == null
        val terrainError = runCatching { terrainSave.saveChanged(scene) }.exceptionOrNull()
        failure = when {
            !sceneManager.saveScene(scene, dir.absolutePath) -> sceneManager.saveError ?: target.absolutePath
            terrainError != null -> "Terrain asset: ${terrainError.message ?: terrainError.javaClass.simpleName}"
            else -> null
        }
        if (terrainError != null) scene.isDirty = true
        if (isNewFile && scene.sourceFile != null) {
            projectManager.changeSceneList { ProjectSceneList.add(it, target) }
        }
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure

    override fun undo() = Unit

    override fun getDisplayName(): String = "Save Scene"
    override fun getTargetName(): String? = scene.name
}
