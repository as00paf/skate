package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.project.CreateFractureDataCommand
import com.pafoid.skate.editor.commands.project.GenerateFractureCommand
import com.pafoid.skate.engine.assets.cpumesh.CpuMesh
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshReader
import com.pafoid.skate.engine.physics3d.destruction.FractureGenerator
import com.pafoid.skate.engine.physics3d.fracture.FractureMesh
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFracture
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
 *
 * The fracture generator (PHY-53, PHY-29 §6.2) cuts a model with [FractureGenerator] and saves the pieces as
 * `<model>_fractured.obj` plus `<model>_fractured.skfracture` naming it, one undoable [GenerateFractureCommand].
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
    /** Reads a model's triangles, normals, UVs and material slots (throws with a reason when it can't). */
    private val readMesh: (File) -> CpuMesh = { CpuMeshReader.read(it.absolutePath) },
) {
    init {
        eventSystem.subscribe<FractureAction.CreateFromModel> { e -> create(e.model) }
        eventSystem.subscribe<FractureAction.Generate> { e -> generate(e.model, e.settings) }
    }

    /** What the generator works on: [model]'s mesh and material names, or the reason it can't be read. */
    class Source(val mesh: FractureMesh?, val materials: List<String>, val failure: String?)

    fun source(model: File): Source = sourceOf(model, readMesh)

    /** Cuts [model] and saves the pieces' OBJ and `.skfracture`; returns the `.skfracture`, or null (the console says why). */
    fun generate(model: File, settings: FractureGenerator.Settings): File? {
        val source = source(model)
        if (source.mesh == null) return fail("msg.fracture.load_failed", model.name, source.failure.orEmpty())
        val generated = when (val result = previewOf(model, settings, source)) {
            is FractureGenerator.Result.Generated -> result
            is FractureGenerator.Result.Rejected -> return fail(rejectionKey(result.reason), model.name)
            null -> return null
        }
        val obj = generatedModelFor(model)
        val target = fileFor(obj)
        val command = GenerateFractureCommand(
            obj, generated.obj, target, { ref -> FractureFormat.encode(generated.data.copy(model = ref)) },
            register = { file -> register(file); reference(file) }, delete = delete,
        )
        undoRedoManager.executeCommand(command)
        if (!command.wasSuccessful()) return fail("msg.fracture.write_failed", obj.name, command.getFailureReason().orEmpty())
        val data = generated.data
        logger.logEditor(strings.getString("msg.fracture.generated", obj.name, target.name, data.pieces.size, data.pieces.count { it.anchored }))
        return target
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

        /** [model]'s mesh and material names read with [readMesh], or the reason it can't be read. */
        fun sourceOf(model: File, readMesh: (File) -> CpuMesh): Source = try {
            val mesh = readMesh(model)
            Source(FractureMesh(mesh.positions, mesh.normals, mesh.uvs, mesh.indices, mesh.triangleMaterials), mesh.materials, null)
        } catch (e: Exception) {
            Source(null, emptyList(), e.message ?: e::class.java.simpleName)
        }

        /** Cuts [model] with [settings] without saving anything: the generator's preview; null when it can't be read. */
        fun previewOf(model: File, settings: FractureGenerator.Settings, source: Source): FractureGenerator.Result? =
            source.mesh?.let { FractureGenerator.generate(it, source.materials, settings, model.nameWithoutExtension) }

        /** Where the generator saves [model]'s pieces: beside it, `<name>_fractured.obj`. */
        fun generatedModelFor(model: File): File = File(model.parentFile, "${model.nameWithoutExtension}_fractured.obj")

        /** The console message for a mesh the generator can't cut. */
        fun rejectionKey(reason: RuntimeFracture.Rejection): String = when (reason) {
            RuntimeFracture.Rejection.EMPTY -> "msg.fracture.generate_empty"
            RuntimeFracture.Rejection.TOO_MANY_TRIANGLES -> "msg.fracture.generate_too_big"
            RuntimeFracture.Rejection.NOT_WATERTIGHT -> "msg.fracture.generate_not_closed"
        }
    }
}
