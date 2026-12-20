package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.scene.AlignAlongPathCommand
import com.pafoid.skate.editor.commands.scene.ArrayCommand
import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.editor.commands.scene.DropToSurfaceCommand
import com.pafoid.skate.engine.ecs.GameObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.joml.Vector3f

/**
 * The placement tools: Array, Drop to Surface and Align Along Path, each one undo step. The editor's
 * Placement window and viewport menu run them here too, with its selection as the targets.
 */
object PlacementOps {
    private val sceneParam = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")
    private val entitiesParam = OpParam(
        "entity", OpParamType.ENTITY, required = true,
        doc = "Object path, Parent/Child; several separated by commas (or a JSON array of paths)",
    )

    /** The objects named by `entity`: one path, comma-separated paths or a JSON array of paths. */
    private fun OpArgs.targets(): EntityOps.Targets {
        val paths = when (val raw = json("entity")) {
            is JsonArray -> raw.map { (it as? JsonPrimitive)?.content ?: throw OpFailure("'entity' must hold paths") }
            else -> string("entity").split(',')
        }.map { it.trim() }.filter { it.isNotEmpty() }
        if (paths.isEmpty()) throw OpFailure("'entity' names no object")
        return EntityOps.Targets(EntityOps.SceneRef(string("scene")), paths)
    }

    private val countDoc = "Copies of each object, 1..${ArrayStep.MAX_COUNT}"

    private fun optional(name: String, doc: String) = OpParam(name, OpParamType.STRING, required = false, doc = doc)

    private fun paths(session: EditorSession, objects: List<GameObject>) =
        JsonArray(objects.map { JsonPrimitive(session.pathOf(it)) })

    data class ArrayArgs(val targets: EntityOps.Targets, val step: ArrayStep)

    val array = object : Operation<ArrayArgs>(
        "scene.array",
        "Array: count copies of each object (children and components included), each one step further than the " +
            "last, under the original's parent; one undo step",
        OpKind.EDIT,
        listOf(
            sceneParam, entitiesParam,
            OpParam("count", OpParamType.INT, required = true, doc = countDoc),
            optional("offset", "x,y,z: the move between two copies, in the parent's space; default 1,0,0"),
            optional("rotation", "x,y,z: Euler degrees added at each copy; default 0,0,0"),
            optional("scale", "x,y,z: scale factor applied at each copy; default 1,1,1"),
        ),
    ) {
        override fun parse(args: OpArgs): ArrayArgs {
            val count = args.int("count", 0)
            if (count !in 1..ArrayStep.MAX_COUNT) throw OpFailure("'count' must be 1..${ArrayStep.MAX_COUNT}")
            fun vec(name: String, default: Vector3f) = args.json(name)?.let { EntityOps.vector(it, name) } ?: default
            val offset = vec("offset", Vector3f(1f, 0f, 0f))
            val step = ArrayStep(count, offset, vec("rotation", Vector3f()), vec("scale", Vector3f(1f)))
            return ArrayArgs(args.targets(), step)
        }

        override fun run(session: EditorSession, args: ArrayArgs): OpResult {
            val scene = args.targets.scene.resolve(session)
            val targets = args.targets.resolve(session, scene)
            val engine = session.engine
            // A serialized copy holds model paths only: resolving loads the meshes, as a paste does.
            val copy = { go: GameObject -> go.copy(engine.serializer).also(engine.sceneManager::resolveReferences) }
            val command = ArrayCommand(targets, args.step, scene, engine.gameObjectManager, copy)
            session.execute(command)
            return OpResult.Ok(JsonObject(mapOf("copies" to paths(session, command.copies))))
        }
    }

    val dropToSurface = object : Operation<EntityOps.Targets>(
        "scene.dropToSurface",
        "Moves each object straight down (or up, when sunk in) until its bottom rests on the first renderable or " +
            "box collider under it, keeping its rotation; one undo step. 'missed' lists objects with nothing " +
            "under them",
        OpKind.EDIT,
        listOf(sceneParam, entitiesParam),
    ) {
        override fun parse(args: OpArgs) = args.targets()

        override fun run(session: EditorSession, args: EntityOps.Targets): OpResult {
            val scene = args.scene.resolve(session)
            val command = DropToSurfaceCommand.plan(scene, args.resolve(session, scene))
            if (command.moved > 0) session.execute(command)
            val missed = paths(session, command.missed)
            return OpResult.Ok(JsonObject(mapOf("moved" to JsonPrimitive(command.moved), "missed" to missed)))
        }
    }

    /** [points] are world positions, in path order. */
    data class Align(val targets: EntityOps.Targets, val points: List<Vector3f>, val faceAlong: Boolean)

    val alignAlongPath = object : Operation<Align>(
        "scene.alignAlongPath",
        "Spreads the objects, in the given order, at equal distances along the polyline through the points (first " +
            "object on the first point, last on the last); one undo step",
        OpKind.EDIT,
        listOf(
            sceneParam, entitiesParam,
            OpParam(
                "points", OpParamType.STRING, required = true,
                doc = "World points in path order, at least 2: x,y,z;x,y,z;... (or a JSON array of [x,y,z])",
            ),
            OpParam(
                "faceAlong", OpParamType.BOOL, required = false,
                doc = "Turn each object about Y so its local +Z points along the path; default false",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Align {
            val points = points(args.json("points")!!)
            if (points.size < 2) throw OpFailure("'points' needs at least 2 points")
            return Align(args.targets(), points, args.bool("faceAlong", false))
        }

        override fun run(session: EditorSession, args: Align): OpResult {
            val scene = args.targets.scene.resolve(session)
            val command = AlignAlongPathCommand.plan(args.targets.resolve(session, scene), args.points, args.faceAlong)
                ?: throw OpFailure("Nothing to place: no object with a Transform")
            session.execute(command)
            return OpResult.Ok(JsonObject(mapOf("moved" to JsonPrimitive(command.moved))))
        }
    }

    private fun points(value: JsonElement): List<Vector3f> = when (value) {
        is JsonArray -> value.map { EntityOps.vector(it, "points") }
        is JsonPrimitive -> value.content.split(';').map { it.trim() }.filter { it.isNotEmpty() }
            .map { EntityOps.vector(JsonPrimitive(it), "points") }
        else -> throw OpFailure("'points' must be x,y,z;x,y,z;...")
    }

    val all: List<Operation<*>> = listOf(array, dropToSurface, alignAlongPath)
}
