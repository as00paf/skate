package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.FractureAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.FractureOps
import com.pafoid.skate.engine.assets.cpumesh.CpuMesh
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshReader
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.destruction.FractureGenerator
import java.io.File

/**
 * Asset Browser › Create Fracture Data and Generate Fracture…: runs [FractureOps.createData] and
 * [FractureOps.generate] on the editor's [session] (the operations the CLI and MCP run) and reports the outcome in the
 * console.
 */
class FractureActionHandler(
    eventSystem: EventSystem,
    private val session: EditorSession,
    private val logger: LoggerService,
    private val strings: StringManager,
    private val readParts: (File) -> List<MeshPart> = FractureOps::readParts,
    private val readMesh: (File) -> CpuMesh = { CpuMeshReader.read(it.absolutePath) },
) {
    init {
        eventSystem.subscribe<FractureAction.CreateFromModel> { e -> create(e.model) }
        eventSystem.subscribe<FractureAction.Generate> { e -> generate(e.model, e.settings) }
    }

    fun generate(model: File, settings: FractureGenerator.Settings): File? =
        when (val outcome = FractureOps.generate.bake(session, FractureOps.GenerateArgs(model.absolutePath, settings, readMesh))) {
            is FractureOps.Outcome.Failed -> fail(outcome)
            is FractureOps.Outcome.Saved -> {
                val (obj, target) = outcome.files
                logger.logEditor(strings.getString("msg.fracture.generated", obj.name, target.name, outcome.pieces, outcome.anchored))
                target
            }
        }

    fun create(model: File): File? =
        when (val outcome = FractureOps.createData.bake(session, FractureOps.CreateArgs(model.absolutePath, readParts))) {
            is FractureOps.Outcome.Failed -> fail(outcome)
            is FractureOps.Outcome.Saved -> {
                if (outcome.skipped.isNotEmpty()) {
                    logger.logEditor(strings.getString("msg.fracture.skipped", model.name, outcome.skipped.size, outcome.skipped.joinToString()), LogLevel.WARN)
                }
                if (outcome.approximated.isNotEmpty()) {
                    logger.logEditor(
                        strings.getString("msg.fracture.approximated", model.name, outcome.approximated.size, outcome.approximated.joinToString()),
                        LogLevel.WARN,
                    )
                }
                val target = outcome.files.single()
                logger.logEditor(strings.getString("msg.fracture.created", target.name, outcome.pieces, outcome.anchored))
                target
            }
        }

    private fun fail(outcome: FractureOps.Outcome.Failed): File? {
        logger.logEditor(strings.getString(outcome.key, *outcome.args.toTypedArray()), LogLevel.ERROR)
        return null
    }
}
