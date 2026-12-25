package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.terrain.TerrainSettingsSave
import com.pafoid.skate.engine.assets.serialization.writeFailureReason
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import java.io.File

class SaveSceneAsCommand(
    private val scene: Scene,
    private val path: String,
    private val sceneManager: SceneManager,
    private val logger: LoggerService,
    private val terrainSave: TerrainSettingsSave = TerrainSettingsSave(),
) : ExecuteOnlyCommand, ReportsFailure {
    override val errorTitleKey = "error.save_scene.title"
    private var failure: String? = null

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure

    override fun execute() {
        failure = null
        val file = File(path)
        val before = scene.sourceFile
        if (sceneManager.isOpenElsewhere(file, scene)) {
            failure = "$path is the file of another open scene: close it first or choose another name"
            return
        }
        val terrainError = runCatching { terrainSave.saveChanged(scene) }.exceptionOrNull()
        try {
            sceneManager.saveSceneAs(scene, file)
            before?.let { SceneFileMoves.copyFoliage(it, file) }
        } catch (e: Exception) {
            failure = "$path: ${writeFailureReason(e)}"
            logger.logEditor("Failed to save scene to $failure", LogLevel.ERROR)
            return
        }
        failure = terrainError?.let { "Terrain asset: ${it.message ?: it.javaClass.simpleName}" }
    }

    override fun undo() = Unit

    override fun getDisplayName(): String = "Save Scene As"
    override fun getTargetName(): String? = scene.name
}
