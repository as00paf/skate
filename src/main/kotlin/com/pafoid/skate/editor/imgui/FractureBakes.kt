package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.FractureOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.cpumesh.CpuMesh
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshReader
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.destruction.FractureGenerator
import java.io.File

@Suppress("SpreadOperator")
class FractureBakes(
    private val session: EditorSession,
    private val logger: LoggerService = session.engine.logger,
    private val strings: StringManager = session.engine.stringManager,
    private val readParts: (File) -> List<MeshPart> = FractureOps::readParts,
    private val readMesh: (File) -> CpuMesh = { CpuMeshReader.read(it.absolutePath) },
) {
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

    companion object {
        val editor: FractureBakes? get() = EditorViews.session?.let { FractureBakes(it) }
    }
}
