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
    fun generate(model: File, settings: FractureGenerator.Settings): File? {
        val args = FractureOps.GenerateArgs(model.absolutePath, settings, readMesh)
        return when (val outcome = FractureOps.generate.bake(session, args)) {
            is FractureOps.Outcome.Failed -> fail(outcome)
            is FractureOps.Outcome.Saved -> {
                val (obj, target) = outcome.files
                log("msg.fracture.generated", obj.name, target.name, outcome.pieces, outcome.anchored)
                target
            }
        }
    }

    fun create(model: File): File? {
        val args = FractureOps.CreateArgs(model.absolutePath, readParts)
        return when (val outcome = FractureOps.createData.bake(session, args)) {
            is FractureOps.Outcome.Failed -> fail(outcome)
            is FractureOps.Outcome.Saved -> {
                if (outcome.skipped.isNotEmpty()) {
                    val skipped = outcome.skipped
                    log("msg.fracture.skipped", model.name, skipped.size, skipped.joinToString(), level = LogLevel.WARN)
                }
                if (outcome.approximated.isNotEmpty()) {
                    val approximated = outcome.approximated
                    val names = approximated.joinToString()
                    log("msg.fracture.approximated", model.name, approximated.size, names, level = LogLevel.WARN)
                }
                val target = outcome.files.single()
                log("msg.fracture.created", target.name, outcome.pieces, outcome.anchored)
                target
            }
        }
    }

    private fun log(key: String, vararg args: Any, level: LogLevel = LogLevel.INFO) {
        logger.logEditor(strings.getString(key, *args), level)
    }

    private fun fail(outcome: FractureOps.Outcome.Failed): File? {
        log(outcome.key, *outcome.args.toTypedArray(), level = LogLevel.ERROR)
        return null
    }

    companion object {
        val editor: FractureBakes? get() = EditorViews.session?.let { FractureBakes(it) }
    }
}
