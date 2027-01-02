package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.scene.AddPathPointCommand
import com.pafoid.skate.editor.commands.scene.CreateDrivingPathCommand
import com.pafoid.skate.editor.operations.OpTargets.SCENE
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.gameplay.vehicle.DrivingLine
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f

object PathOps {
    const val DEFAULT_NAME = "Driving Path"
    private const val DEFAULT_HALF_WIDTH = 5f
    private val halfWidths = 0.5f..100f

    data class Create(
        val scene: EntityOps.SceneRef,
        val points: List<Vector3f>,
        val name: String = DEFAULT_NAME,
        val loop: Boolean = true,
        val halfWidth: Float = DEFAULT_HALF_WIDTH,
    )

    val create = object : Operation<Create>(
        "path.create",
        "Creates the path a car with a VehicleDriverComponent follows: an object with a DrivingPathComponent whose " +
            "children are the points, in driving order. A smooth line runs through them. Returns the object and the " +
            "line's length in metres. One undo step",
        OpKind.EDIT,
        listOf(
            SCENE,
            OpParam(
                "points", OpParamType.STRING, required = true,
                doc = "World points on the middle of the road, in driving order, the first on the start line; " +
                    "at least 3, or 2 without loop: x,y,z;x,y,z;... (or a JSON array of [x,y,z])",
                orArray = true,
            ),
            OpParam(
                "name", OpParamType.STRING, required = false,
                doc = "Object name; default $DEFAULT_NAME. A number is added when the scene has one of that name",
            ),
            OpParam(
                "loop", OpParamType.BOOL, required = false,
                doc = "The last point leads to the first; default true",
            ),
            OpParam(
                "halfWidth", OpParamType.FLOAT, required = false,
                doc = "Metres from the line to the edge of the road, $halfWidths; default $DEFAULT_HALF_WIDTH",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Create {
            val points = PlacementOps.points(args.json("points") ?: throw OpFailure("'points' is required"))
            val halfWidth = args.float("halfWidth", DEFAULT_HALF_WIDTH)
            if (halfWidth !in halfWidths) throw OpFailure("'halfWidth' must be in $halfWidths")
            val name = args.optString("name") ?: DEFAULT_NAME
            return Create(EntityOps.SceneRef(args.string("scene")), points, name, args.bool("loop", true), halfWidth)
        }

        override fun run(session: EditorSession, args: Create): OpResult {
            val scene = args.scene.resolve(session)
            val line = DrivingLine.through(args.points, args.loop)
                ?: throw OpFailure("'points' needs at least ${if (args.loop) "3 different points" else "2"}")
            val objects = session.engine.gameObjectManager
            val command = CreateDrivingPathCommand(args.name, args.points, args.loop, args.halfWidth, scene, objects)
            session.execute(command)
            return OpResult.Ok(
                buildJsonObject {
                    put("entity", command.gameObject?.let(session::pathOf))
                    put("length", line.length)
                },
            )
        }
    }

    data class AddPoint(val target: EntityOps.Targets, val position: Vector3f? = null)

    val addPoint = object : Operation<AddPoint>(
        "path.addPoint",
        "Adds a point to a driving path, right after the given one; returns its object path. One undo step",
        OpKind.EDIT,
        listOf(
            SCENE,
            OpParam(
                "entity", OpParamType.ENTITY, required = true,
                doc = "The point to add one after, or the path itself: after its last point",
            ),
            OpParam(
                "position", OpParamType.STRING, required = false,
                doc = "World x,y,z; default halfway to the next point, on the line, or further on past an open end",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): AddPoint {
            val target = EntityOps.Targets(EntityOps.SceneRef(args.string("scene")), listOf(args.string("entity")))
            return AddPoint(target, args.json("position")?.let { EntityOps.vector(it, "position") })
        }

        override fun run(session: EditorSession, args: AddPoint): OpResult {
            val scene = args.target.scene.resolve(session)
            val target = args.target.resolve(session, scene).single()
            val path = pathWith(target) ?: throw OpFailure("'${target.name}' is no driving path and no point of one")
            val after = target.takeIf { it !== path }
            val objects = session.engine.gameObjectManager
            val command = AddPathPointCommand(path, after, args.position, scene, objects)
            session.execute(command)
            return OpResult.Ok(JsonPrimitive(command.gameObject?.let(session::pathOf)))
        }
    }

    fun pathWith(target: GameObject): GameObject? =
        listOfNotNull(target, target.parent).firstOrNull { it.getComponent<DrivingPathComponent>() != null }

    val all: List<Operation<*>> = listOf(create, addPoint)
}
