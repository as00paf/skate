package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.CreateFractureDataCommand
import com.pafoid.skate.editor.commands.project.GenerateFractureCommand
import com.pafoid.skate.engine.assets.cpumesh.CpuMesh
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshReader
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import com.pafoid.skate.engine.physics3d.destruction.FractureGenerator
import com.pafoid.skate.engine.physics3d.destruction.PrefracturedImport
import com.pafoid.skate.engine.physics3d.fracture.FractureMesh
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFracture
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/**
 * Fracture bakes, as the Asset Browser makes them: a pre-fractured model's `.skfracture` (Create Fracture Data) and a
 * generated fracture (Generate Fracture…). Both read the model on the CPU, so they run in a headless session too.
 * The editor calls [Bake.bake] and shows the [Outcome] in its own language; the tools get [Outcome.toResult].
 */
object FractureOps {
    sealed class Outcome {
        class Saved(
            val files: List<File>,
            val pieces: Int,
            val anchored: Int,
            /** Parts left out: too few points for a hull. */
            val skipped: List<String> = emptyList(),
            /** Parts that are not closed: volume and centre from their bounding box. */
            val approximated: List<String> = emptyList(),
        ) : Outcome()

        /** [key] and [args] are the editor's string; [message] is the same in English, for the tools. */
        class Failed(val key: String, val args: List<Any>, val message: String) : Outcome()

        fun toResult(): OpResult = when (this) {
            is Failed -> OpResult.Failed(message)
            is Saved -> OpResult.Ok(
                JsonObject(
                    mapOf(
                        "files" to JsonArray(files.map { JsonPrimitive(it.path) }),
                        "pieces" to JsonPrimitive(pieces),
                        "anchored" to JsonPrimitive(anchored),
                        "skipped" to JsonArray(skipped.map(::JsonPrimitive)),
                        "approximated" to JsonArray(approximated.map(::JsonPrimitive)),
                    ),
                ),
            )
        }
    }

    /** An operation whose typed entry point, [bake], keeps the outcome the editor localizes. */
    abstract class Bake<A>(id: String, description: String, params: List<OpParam>) : Operation<A>(id, description, OpKind.EDIT, params) {
        abstract fun bake(session: EditorSession, args: A): Outcome

        override fun run(session: EditorSession, args: A): OpResult = bake(session, args).toResult()
    }

    /** [model] relative to the project folder unless absolute; [readParts] gives its mesh parts (CPU, by default). */
    class CreateArgs(val model: String, val readParts: (File) -> List<MeshPart> = FractureOps::readParts)

    val createData = object : Bake<CreateArgs>(
        "fracture.create",
        "Writes <model>.skfracture beside a pre-fractured model: one piece per mesh part, parts named *anchor* stay fixed",
        listOf(OpParam("model", OpParamType.PATH, required = true, doc = "Model file, relative to the project folder")),
    ) {
        override fun parse(args: OpArgs) = CreateArgs(args.string("model"))

        override fun bake(session: EditorSession, args: CreateArgs): Outcome {
            val model = session.file(args.model)
            val parts = try {
                args.readParts(model)
            } catch (e: Exception) {
                return loadFailed(model, e)
            }
            val built = PrefracturedImport.build(parts, session.reference(model))
            if (built.data.pieces.isEmpty()) {
                return Outcome.Failed("msg.fracture.no_pieces", listOf(model.name), "${model.name} has no part that can be a piece")
            }
            val target = fileFor(model)
            val registry = session.projects.assetRegistry()
            val command = CreateFractureDataCommand(
                target, FractureFormat.encode(built.data),
                register = { registry?.register(it) },
                delete = { registry?.delete(it) ?: it.delete() },
            )
            session.undoRedo.executeCommand(command)
            if (!command.wasSuccessful()) return writeFailed(target, command.getFailureReason())
            val pieces = built.data.pieces
            return Outcome.Saved(listOf(target), pieces.size, pieces.count { it.anchored }, built.skipped, built.approximated)
        }
    }

    /** [model] relative to the project folder unless absolute; [readMesh] reads it (CPU, by default). */
    class GenerateArgs(
        val model: String,
        val settings: FractureGenerator.Settings,
        val readMesh: (File) -> CpuMesh = { CpuMeshReader.read(it.absolutePath) },
    )

    val generate = object : Bake<GenerateArgs>(
        "fracture.generate",
        "Cuts a closed model into pieces: writes <model>_fractured.obj and its .skfracture",
        listOf(
            OpParam("model", OpParamType.PATH, required = true, doc = "Model file, relative to the project folder"),
            OpParam("pieces", OpParamType.INT, required = false, doc = "${FractureGenerator.MIN_PIECES}..${FractureGenerator.MAX_PIECES}, default ${FractureGenerator.DEFAULT_PIECES}"),
            OpParam("seed", OpParamType.INT, required = false, doc = "Random seed, default 1"),
            OpParam("interiorMaterial", OpParamType.STRING, required = false, doc = "Material of the cut faces; default each piece's surface material"),
            OpParam("keepBase", OpParamType.BOOL, required = false, doc = "Keep an anchored base piece at the bottom"),
        ),
    ) {
        override fun parse(args: OpArgs): GenerateArgs {
            val pieces = args.int("pieces", FractureGenerator.DEFAULT_PIECES)
            if (pieces !in FractureGenerator.MIN_PIECES..FractureGenerator.MAX_PIECES) {
                throw OpFailure("'pieces' must be in ${FractureGenerator.MIN_PIECES}..${FractureGenerator.MAX_PIECES}")
            }
            val settings = FractureGenerator.Settings(
                pieces = pieces,
                seed = args.int("seed", 1).toLong(),
                interiorMaterial = args.optString("interiorMaterial").orEmpty(),
                keepBase = args.bool("keepBase", false),
            )
            return GenerateArgs(args.string("model"), settings)
        }

        override fun bake(session: EditorSession, args: GenerateArgs): Outcome {
            val model = session.file(args.model)
            val source = sourceOf(model, args.readMesh)
            if (source.mesh == null) return loadFailed(model, source.failure.orEmpty())
            val generated = when (val result = previewOf(model, args.settings, source)) {
                is FractureGenerator.Result.Generated -> result
                is FractureGenerator.Result.Rejected -> return rejected(model, result.reason)
                null -> return loadFailed(model, source.failure.orEmpty())
            }
            val obj = generatedModelFor(model)
            val target = fileFor(obj)
            val registry = session.projects.assetRegistry()
            val command = GenerateFractureCommand(
                obj, generated.obj, target, { ref -> FractureFormat.encode(generated.data.copy(model = ref)) },
                register = { file -> registry?.register(file)?.value ?: file.path },
                delete = { registry?.delete(it) ?: it.delete() },
            )
            session.undoRedo.executeCommand(command)
            if (!command.wasSuccessful()) return writeFailed(obj, command.getFailureReason())
            val pieces = generated.data.pieces
            return Outcome.Saved(listOf(obj, target), pieces.size, pieces.count { it.anchored })
        }
    }

    val all: List<Operation<*>> = listOf(createData, generate)

    /** A model's mesh parts as the editor loads them (import transform applied), read on the CPU. */
    fun readParts(model: File): List<MeshPart> =
        AssimpLoader.readFile(model.absolutePath).parts.map { MeshPart(vertices = it.positions, indices = it.indices, name = it.name) }

    class Source(val mesh: FractureMesh?, val materials: List<String>, val failure: String?)

    fun sourceOf(model: File, readMesh: (File) -> CpuMesh): Source = try {
        val mesh = readMesh(model)
        Source(FractureMesh(mesh.positions, mesh.normals, mesh.uvs, mesh.indices, mesh.triangleMaterials), mesh.materials, null)
    } catch (e: Exception) {
        Source(null, emptyList(), e.message ?: e::class.java.simpleName)
    }

    fun previewOf(model: File, settings: FractureGenerator.Settings, source: Source): FractureGenerator.Result? =
        source.mesh?.let { FractureGenerator.generate(it, source.materials, settings, model.nameWithoutExtension) }

    fun fileFor(model: File): File = File(model.parentFile, "${model.nameWithoutExtension}.${FractureData.EXTENSION}")

    fun generatedModelFor(model: File): File = File(model.parentFile, "${model.nameWithoutExtension}_fractured.obj")

    fun rejectionKey(reason: RuntimeFracture.Rejection): String = when (reason) {
        RuntimeFracture.Rejection.EMPTY -> "msg.fracture.generate_empty"
        RuntimeFracture.Rejection.TOO_MANY_TRIANGLES -> "msg.fracture.generate_too_big"
        RuntimeFracture.Rejection.NOT_WATERTIGHT -> "msg.fracture.generate_not_closed"
    }

    private fun rejected(model: File, reason: RuntimeFracture.Rejection): Outcome.Failed {
        val why = when (reason) {
            RuntimeFracture.Rejection.EMPTY -> "has no triangles to cut"
            RuntimeFracture.Rejection.TOO_MANY_TRIANGLES -> "has too many triangles to cut"
            RuntimeFracture.Rejection.NOT_WATERTIGHT -> "is not closed, so it can't be cut into solid pieces"
        }
        return Outcome.Failed(rejectionKey(reason), listOf(model.name), "${model.name} $why")
    }

    private fun loadFailed(model: File, e: Exception) = loadFailed(model, e.message ?: e::class.java.simpleName)

    private fun loadFailed(model: File, reason: String) =
        Outcome.Failed("msg.fracture.load_failed", listOf(model.name, reason), "Cannot read ${model.name}: $reason")

    private fun writeFailed(file: File, reason: String?) =
        Outcome.Failed("msg.fracture.write_failed", listOf(file.name, reason.orEmpty()), "Cannot save ${file.name}: ${reason.orEmpty()}")

    private fun EditorSession.file(path: String): File =
        File(path).takeIf { it.isAbsolute } ?: File(projects.getProjectDirectory() ?: projectFile.parentFile, path)

    /** The model's GUID once registered (how a `.skfracture` names it), else its path. */
    private fun EditorSession.reference(model: File): String = projects.assetRegistry()?.register(model)?.value ?: model.path
}
