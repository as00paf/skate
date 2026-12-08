package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.project.CreateFractureDataCommand
import com.pafoid.skate.editor.events.FractureAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.loading.AssetResult
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import com.pafoid.skate.engine.physics3d.destruction.PrefracturedImport
import java.io.File

/**
 * Asset Browser › Create Fracture Data (EDT-154, PHY-29 §6.2): builds the `.skfracture` of a pre-fractured model (one
 * mesh part per piece, as Blender's Cell Fracture exports them) with [PrefracturedImport] and saves it beside the model
 * as `<model>.skfracture`, one undoable [CreateFractureDataCommand]. Parts left out or measured from their bounding box
 * are listed in the console. Main thread (the model loads through the assets manager).
 */
class FractureActionHandler(
    eventSystem: EventSystem,
    private val undoRedoManager: UndoRedoManager,
    private val logger: LoggerService,
    private val strings: StringManager,
    /** Loads the model file. */
    private val loadModel: (File) -> AssetResult<`3dModel`>,
    /** The model's reference in the project: its GUID (registered on the way), or its path without a project. */
    private val reference: (File) -> String,
    private val register: (File) -> Unit = {},
    private val delete: (File) -> Unit = { it.delete() },
) {
    init {
        eventSystem.subscribe<FractureAction.CreateFromModel> { e -> create(e.model) }
    }

    /** Builds and saves the fracture data of [model]; returns the written file, or null (the console says why). */
    fun create(model: File): File? {
        val loaded = when (val result = loadModel(model)) {
            is AssetResult.Success -> result.value
            is AssetResult.Failure -> return fail("msg.fracture.load_failed", model.name, result.reason)
        }
        val built = PrefracturedImport.build(loaded, reference(model))
        if (built.data.pieces.isEmpty()) return fail("msg.fracture.no_pieces", model.name)
        if (built.skipped.isNotEmpty()) {
            logger.logEditor(strings.getString("msg.fracture.skipped", model.name, built.skipped.size, built.skipped.joinToString()), LogLevel.WARN)
        }
        if (built.approximated.isNotEmpty()) {
            logger.logEditor(strings.getString("msg.fracture.approximated", model.name, built.approximated.size, built.approximated.joinToString()), LogLevel.WARN)
        }

        val target = fileFor(model)
        val command = CreateFractureDataCommand(target, FractureFormat.encode(built.data), register, delete)
        undoRedoManager.executeCommand(command)
        if (!command.wasSuccessful()) return fail("msg.fracture.write_failed", target.name, command.getFailureReason().orEmpty())
        logger.logEditor(strings.getString("msg.fracture.created", target.name, built.data.pieces.size, built.data.pieces.count { it.anchored }))
        return target
    }

    private fun fail(key: String, vararg args: Any): File? {
        logger.logEditor(strings.getString(key, *args), LogLevel.ERROR)
        return null
    }

    companion object {
        /** Where a model's fracture data goes: beside it, `<name>.skfracture`. */
        fun fileFor(model: File): File = File(model.parentFile, "${model.nameWithoutExtension}.${FractureData.EXTENSION}")
    }
}
