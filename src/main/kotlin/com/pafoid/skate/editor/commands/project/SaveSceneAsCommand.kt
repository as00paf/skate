package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.SceneAction
import java.io.File

/** Writes [scene] to [path] and renames it after the file. The caller picks [path] (the editor asks with a dialog). */
class SaveSceneAsCommand(
    private val scene: Scene,
    private val path: String,
    private val serializer: Serializer,
    private val logger: LoggerService,
    private val eventSystem: EventSystem,
) : ExecuteOnlyCommand, ReportsFailure {
    override val errorTitleKey = "error.save_scene.title"
    private var failure: String? = null

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure

    override fun execute() {
        failure = null
        val oldName = scene.name
        scene.name = File(path).nameWithoutExtension
        try {
            File(path).writeText(serializer.encodeFile(FileKind.SCENE, scene))
            logger.logEditor("Scene saved to $path")
        } catch (e: Exception) {
            // The scene keeps its old name when the new file could not be written.
            scene.name = oldName
            failure = "$path: ${e.message ?: e.javaClass.simpleName}"
            logger.logEditor("Failed to save scene to $failure", LogLevel.ERROR)
            return
        }
        scene.isDirty = false
        eventSystem.publish(SceneAction.Saved(scene))
    }

    override fun undo() {
        // Save operations are not reversible
    }

    override fun getDisplayName(): String = "Save Scene As"
    override fun getTargetName(): String? = scene.name
}
