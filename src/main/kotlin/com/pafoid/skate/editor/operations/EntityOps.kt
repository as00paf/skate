package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.commands.commandForEach
import com.pafoid.skate.editor.commands.objects.LockToggleCommand
import com.pafoid.skate.editor.commands.objects.RenameGameObjectCommand
import com.pafoid.skate.editor.commands.objects.ReparentGameObjectCommand
import com.pafoid.skate.editor.commands.objects.SetGameObjectEnabledCommand
import com.pafoid.skate.editor.commands.objects.SetGameObjectTagCommand
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.commands.objects.UiRectCommand
import com.pafoid.skate.editor.commands.objects.VisibilityToggleCommand
import com.pafoid.skate.editor.commands.scene.CreateGameObjectCommand
import com.pafoid.skate.editor.commands.scene.CreateLightCommand
import com.pafoid.skate.editor.commands.scene.CreatePrimitiveCommand
import com.pafoid.skate.editor.commands.scene.CreateUiCommand
import com.pafoid.skate.editor.commands.scene.DeleteGameObjectCommand
import com.pafoid.skate.editor.commands.scene.DuplicateGameObjectCommand
import com.pafoid.skate.editor.data.PrimitiveType
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.render.data.LightType
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import org.joml.Vector3f

object EntityOps {
    data class SceneRef(val name: String, val scene: Scene? = null) {
        fun resolve(session: EditorSession): Scene = scene ?: session.scene(name)

        companion object {
            fun of(scene: Scene) = SceneRef(scene.name, scene)
        }
    }

    data class Targets(val scene: SceneRef, val paths: List<String> = emptyList(), val objects: List<GameObject>? = null) {
        fun resolve(session: EditorSession, scene: Scene): List<GameObject> = objects ?: paths.map { session.entity(scene, it) }

        companion object {
            fun of(scene: Scene, objects: List<GameObject>) = Targets(SceneRef.of(scene), objects = objects)
        }
    }

    private val sceneParam = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")
    private val entityParam = OpParam("entity", OpParamType.ENTITY, required = true, doc = "Object path, Parent/Child")

    private fun OpArgs.sceneRef() = SceneRef(string("scene"))
    private fun OpArgs.target() = Targets(sceneRef(), listOf(string("entity")))

    data class Create(
        val scene: SceneRef,
        val objects: List<GameObject>,
        val parent: GameObject? = null,
        val parentPath: String? = null,
    )

    val create = object : Operation<Create>(
        "entity.create", "Creates an empty object (with a Transform) in a scene", OpKind.EDIT,
        listOf(
            sceneParam,
            OpParam("name", OpParamType.STRING, required = false, doc = "Object name; default GameObject"),
            OpParam("parent", OpParamType.ENTITY, required = false, doc = "Parent object path; default the scene root"),
            OpParam("position", OpParamType.STRING, required = false, doc = "x,y,z"),
        ),
    ) {
        override fun parse(args: OpArgs): Create {
            val transform = Transform().apply { args.json("position")?.let { translation.set(vector(it, "position")) } }
            val obj = GameObject(args.optString("name") ?: "GameObject").addComponent(transform)
            return Create(args.sceneRef(), listOf(obj), parentPath = args.optString("parent"))
        }

        override fun run(session: EditorSession, args: Create): OpResult {
            val scene = args.scene.resolve(session)
            val parent = args.parent ?: args.parentPath?.let { session.entity(scene, it) } ?: scene
            val manager = session.engine.gameObjectManager
            executeEach(session, "command.CompositeCommand.paste", "Paste", args.objects, scene, selectAfter = { args.objects }) {
                CreateGameObjectCommand(it, scene, manager, parent)
            }
            return OpResult.Ok(JsonArray(args.objects.map { JsonPrimitive(it.name) }))
        }
    }

    data class CreatePrimitive(
        val scene: SceneRef,
        val name: String,
        val type: PrimitiveType,
        val halfExtents: Vector3f,
        val body: BodyType? = BodyType.Static,
        val place: Vector3f? = null,
    )

    val createPrimitive = object : Operation<CreatePrimitive>(
        "entity.createPrimitive", "Creates a primitive at 0,1,0 in a scene: its mesh, a collider that fits it and a rigid body (static by default)", OpKind.EDIT,
        listOf(
            sceneParam,
            OpParam("type", OpParamType.STRING, required = true, doc = enumValues<PrimitiveType>().joinToString(", ")),
            OpParam("name", OpParamType.STRING, required = false, doc = "Object name; default the type"),
            OpParam("halfExtents", OpParamType.STRING, required = false, doc = "x,y,z: the Transform's scale, mesh and collider follow it; default 0.5,0.5,0.5"),
            OpParam("body", OpParamType.STRING, required = false, doc = "Rigid body type: ${BodyType.entries.joinToString("|") { it.name.uppercase() }}|NONE (collider only); default STATIC"),
        ),
    ) {
        override fun parse(args: OpArgs): CreatePrimitive {
            val type = enumArg<PrimitiveType>(args.string("type"), "type")
            val halfExtents = args.json("halfExtents")?.let { vector(it, "halfExtents") } ?: Vector3f(0.5f)
            val body = when (val raw = args.optString("body")) {
                null -> BodyType.Static
                else -> if (raw.equals("none", ignoreCase = true)) null else enumArg<BodyType>(raw, "body")
            }
            return CreatePrimitive(args.sceneRef(), args.optString("name") ?: displayName(type), type, halfExtents, body)
        }

        override fun run(session: EditorSession, args: CreatePrimitive): OpResult {
            val scene = args.scene.resolve(session)
            val engine = session.engine
            val objects = engine.gameObjectManager
            val assets = engine.assetsManager
            session.execute(
                CreatePrimitiveCommand(
                    args.name, args.type, args.halfExtents, scene, objects, assets, args.body, args.place,
                ),
            )
            return OpResult.Ok(JsonPrimitive(args.name))
        }
    }

    data class CreateLight(val scene: SceneRef, val name: String, val type: LightType, val place: Vector3f? = null)

    val createLight = object : Operation<CreateLight>(
        "entity.createLight", "Creates a light object in a scene", OpKind.EDIT,
        listOf(
            sceneParam,
            OpParam("type", OpParamType.STRING, required = true, doc = enumValues<LightType>().joinToString(", ")),
            OpParam("name", OpParamType.STRING, required = false, doc = "Object name; default <Type> Light"),
        ),
    ) {
        override fun parse(args: OpArgs): CreateLight {
            val type = enumArg<LightType>(args.string("type"), "type")
            return CreateLight(args.sceneRef(), args.optString("name") ?: "${displayName(type)} Light", type)
        }

        override fun run(session: EditorSession, args: CreateLight): OpResult {
            val scene = args.scene.resolve(session)
            val objects = session.engine.gameObjectManager
            session.execute(CreateLightCommand(args.name, args.type, scene, objects, args.place))
            return OpResult.Ok(JsonPrimitive(args.name))
        }
    }

    data class CreateUi(
        val scene: SceneRef,
        val kind: UiKind,
        val parent: GameObject? = null,
        val parentPath: String? = null,
    )

    val createUi = object : Operation<CreateUi>(
        "entity.createUi", "Creates a UI element (and a canvas when the scene has none)", OpKind.EDIT,
        listOf(
            sceneParam,
            OpParam("kind", OpParamType.STRING, required = true, doc = enumValues<UiKind>().joinToString(", ")),
            OpParam("parent", OpParamType.ENTITY, required = false, doc = "Parent UI object path"),
        ),
    ) {
        override fun parse(args: OpArgs) =
            CreateUi(args.sceneRef(), enumArg<UiKind>(args.string("kind"), "kind"), parentPath = args.optString("parent"))

        override fun run(session: EditorSession, args: CreateUi): OpResult {
            val scene = args.scene.resolve(session)
            val parent = args.parent ?: args.parentPath?.let { session.entity(scene, it) }
            session.execute(CreateUiCommand(args.kind, scene, parent))
            return OpResult.Ok(scene.selectedGameObject?.let { JsonPrimitive(session.pathOf(it)) } ?: JsonNull)
        }
    }

    data class Step(val offset: Vector3f, val rotation: Vector3f = Vector3f())

    data class Duplicate(
        val targets: Targets,
        val step: Step = DEFAULT_STEP,
        val stepOf: Map<GameObject, Step> = emptyMap(),
    ) {
        companion object {
            val DEFAULT_STEP: Step get() = Step(DuplicateGameObjectCommand.DEFAULT_OFFSET)
        }
    }

    val duplicate = object : Operation<Duplicate>(
        "entity.duplicate", "Duplicates an object, with its children and components, next to the original", OpKind.EDIT,
        listOf(
            sceneParam, entityParam,
            OpParam(
                "offset", OpParamType.STRING, required = false,
                doc = "x,y,z: the copy's move from the original, in its parent's space; default 1,0,0",
            ),
            OpParam(
                "rotation", OpParamType.STRING, required = false,
                doc = "x,y,z: Euler degrees added to the copy's rotation; default 0,0,0",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Duplicate {
            val offset = args.json("offset")?.let { vector(it, "offset") } ?: DuplicateGameObjectCommand.DEFAULT_OFFSET
            val rotation = args.json("rotation")?.let { vector(it, "rotation") } ?: Vector3f()
            return Duplicate(args.target(), Step(offset, rotation))
        }

        override fun run(session: EditorSession, args: Duplicate): OpResult {
            val scene = args.targets.scene.resolve(session)
            val targets = args.targets.resolve(session, scene)
            val manager = session.engine.gameObjectManager
            val copiesOf = { cmds: List<Command> -> cmds.mapNotNull { (it as? DuplicateGameObjectCommand)?.gameObject } }
            val command = executeEach(session, "command.CompositeCommand.duplicate", "Duplicate", targets, scene, selectAfter = copiesOf) {
                val step = args.stepOf[it] ?: args.step
                val (offset, rotation) = step
                DuplicateGameObjectCommand(it, scene, manager, Vector3f(offset), Vector3f(rotation), session::copyOf)
            }
            val copies = copiesOf((command as? CompositeCommand)?.commands ?: listOfNotNull(command))
            return OpResult.Ok(JsonArray(copies.map { JsonPrimitive(it.name) }))
        }
    }

    val delete = object : Operation<Targets>(
        "entity.delete", "Deletes an object and its children", OpKind.EDIT, listOf(sceneParam, entityParam),
    ) {
        override fun parse(args: OpArgs) = args.target()
        override fun run(session: EditorSession, args: Targets): OpResult {
            val scene = args.scene.resolve(session)
            val requested = args.resolve(session, scene)
            val targets = requested.filter { it !== scene.prefabRoot }
            if (targets.isEmpty() && requested.isNotEmpty()) throw OpFailure("The prefab's root object cannot be deleted")
            val manager = session.engine.gameObjectManager
            executeEach(session, "command.CompositeCommand.delete", "Delete", targets, scene) { DeleteGameObjectCommand(it, scene, manager) }
            return OpResult.Ok(JsonPrimitive(targets.size))
        }
    }

    private val keepLocalParam = OpParam(
        "keepLocal", OpParamType.BOOL, required = false,
        doc = "Keep the position, rotation and scale numbers, which then count from the new parent, so the object " +
            "moves; default false: it stays where it is",
    )

    data class Reparent(
        val targets: Targets,
        val parent: GameObject? = null,
        val parentPath: String? = null,
        val keepLocal: Boolean = false,
    )

    val reparent = object : Operation<Reparent>(
        "entity.reparent",
        "Moves an object under another one, or to the scene root; it stays where it is in the scene",
        OpKind.EDIT,
        listOf(
            sceneParam, entityParam,
            OpParam("parent", OpParamType.ENTITY, required = false, doc = "New parent path; default the scene root"),
            keepLocalParam,
        ),
    ) {
        override fun parse(args: OpArgs) =
            Reparent(args.target(), parentPath = args.optString("parent"), keepLocal = args.bool("keepLocal", false))

        override fun run(session: EditorSession, args: Reparent): OpResult {
            val scene = args.targets.scene.resolve(session)
            val wanted = args.parent ?: args.parentPath?.let { session.entity(scene, it) } ?: scene
            val newParent = if (wanted === scene) scene.prefabRoot ?: scene else wanted
            val valid = args.targets.resolve(session, scene).filter { ReparentGameObjectCommand.isValid(it, newParent) }
            executeEach(session, "command.CompositeCommand.reparent", "Reparent", valid, scene, { scene.selectedGameObjects }) {
                if (ReparentGameObjectCommand.isValid(it, newParent)) {
                    ReparentGameObjectCommand(it, newParent, scene, keepLocal = args.keepLocal)
                } else {
                    null
                }
            }
            if (valid.isNotEmpty()) scene.isDirty = true
            return OpResult.Ok(JsonPrimitive(valid.size))
        }
    }

    data class Reorder(
        val targets: Targets,
        val sibling: GameObject? = null,
        val siblingPath: String? = null,
        val after: Boolean = false,
        val keepLocal: Boolean = false,
    )

    val reorder = object : Operation<Reorder>(
        "entity.reorder",
        "Puts an object just before or after another one in the hierarchy, under the same parent as that one; " +
            "of two UI elements with the same zOrder, the later one is drawn on top",
        OpKind.EDIT,
        listOf(
            sceneParam, entityParam,
            OpParam("before", OpParamType.ENTITY, required = false, doc = "The object to put it before; this or after"),
            OpParam("after", OpParamType.ENTITY, required = false, doc = "The object to put it after; this or before"),
            keepLocalParam,
        ),
    ) {
        override fun parse(args: OpArgs): Reorder {
            val before = args.optString("before")
            val after = args.optString("after")
            if ((before == null) == (after == null)) throw OpFailure("$id needs 'before' or 'after', not both")
            return Reorder(
                args.target(),
                siblingPath = before ?: after,
                after = after != null,
                keepLocal = args.bool("keepLocal", false),
            )
        }

        override fun run(session: EditorSession, args: Reorder): OpResult {
            val scene = args.targets.scene.resolve(session)
            val sibling = args.sibling ?: session.entity(scene, args.siblingPath.orEmpty())
            val parent = sibling.parent ?: throw OpFailure("'${sibling.name}' is not in the scene")
            if (sibling === scene.prefabRoot) throw OpFailure("A prefab has one root object: nothing can go beside it")

            val asked = args.targets.resolve(session, scene)
                .filter { ReparentGameObjectCommand.fits(it, parent) }.toSet()
            val moved = if (asked.size > 1) descendants(scene).filter { it in asked } else asked.toList()
            val now = parent.persistentChildren
            val next = now.drop(now.indexOf(sibling) + if (args.after) 1 else 0).firstOrNull { it !in asked }
            val rest = now.filter { it !in asked }
            val at = if (next == null) rest.size else rest.indexOf(next)
            if (rest.take(at) + moved + rest.drop(at) == now) return OpResult.Ok(JsonPrimitive(0))

            val key = "command.CompositeCommand.reorder"
            executeEach(session, key, "Reorder", moved, scene, { scene.selectedGameObjects }) {
                ReparentGameObjectCommand(it, parent, scene, next, args.keepLocal)
            }
            scene.isDirty = true
            return OpResult.Ok(JsonPrimitive(moved.size))
        }
    }

    private fun descendants(node: GameObject): List<GameObject> = node.children.flatMap { listOf(it) + descendants(it) }

    data class Rename(val target: Targets, val newName: String)

    val rename = object : Operation<Rename>(
        "entity.rename", "Renames an object", OpKind.EDIT,
        listOf(sceneParam, entityParam, OpParam("name", OpParamType.STRING, required = true, doc = "New name")),
    ) {
        override fun parse(args: OpArgs) = Rename(args.target(), args.string("name"))
        override fun run(session: EditorSession, args: Rename): OpResult {
            val scene = args.target.scene.resolve(session)
            val gameObject = args.target.resolve(session, scene).single()
            val oldName = gameObject.name
            if (args.newName.isBlank() || oldName == args.newName) return OpResult.Ok()
            session.execute(RenameGameObjectCommand(gameObject, args.newName, oldName))
            return OpResult.Ok(JsonPrimitive(args.newName))
        }
    }

    data class SetTag(val target: Targets, val tag: String)

    val setTag = object : Operation<SetTag>(
        "entity.setTag",
        "Sets the tag the engine and scripts find an object by, such as AmmoWidget; an empty tag clears it",
        OpKind.EDIT,
        listOf(
            sceneParam,
            entityParam,
            OpParam("tag", OpParamType.STRING, required = true, doc = "New tag, matched exactly; empty clears it"),
        ),
    ) {
        override fun parse(args: OpArgs) = SetTag(args.target(), args.string("tag"))
        override fun run(session: EditorSession, args: SetTag): OpResult {
            val scene = args.target.scene.resolve(session)
            val gameObject = args.target.resolve(session, scene).single()
            val tag = args.tag.trim()
            if (tag != gameObject.tag) session.execute(SetGameObjectTagCommand(gameObject, tag))
            return OpResult.Ok(JsonPrimitive(tag))
        }
    }

    data class Flag(val target: Targets, val value: Boolean)

    private fun flagOp(id: String, description: String, name: String, command: (GameObject, Boolean) -> Command) =
        object : Operation<Flag>(
            id, description, OpKind.EDIT,
            listOf(sceneParam, entityParam, OpParam(name, OpParamType.BOOL, required = true, doc = description)),
        ) {
            override fun parse(args: OpArgs) = Flag(args.target(), args.bool(name, false))
            override fun run(session: EditorSession, args: Flag): OpResult {
                val scene = args.target.scene.resolve(session)
                session.execute(command(args.target.resolve(session, scene).single(), args.value))
                return OpResult.Ok()
            }
        }

    val setEnabled = flagOp("entity.setEnabled", "Enables or disables an object (and so its children)", "enabled") { go, on ->
        SetGameObjectEnabledCommand(go, on)
    }

    val setVisible = flagOp("entity.setVisible", "Shows or hides an object in the editor views", "visible") { go, on ->
        VisibilityToggleCommand(go, on)
    }

    val setLocked = flagOp("entity.setLocked", "Locks an object against picking and moving in the viewport", "locked") { go, on ->
        LockToggleCommand(go, on)
    }

    data class TransformEdit(
        val target: Targets? = null,
        val position: Vector3f? = null,
        val rotation: Vector3f? = null,
        val scale: Vector3f? = null,
        val entries: List<TransformCommand.Entry> = emptyList(),
    )

    val transform = object : Operation<TransformEdit>(
        "entity.transform", "Sets an object's local position, rotation (Euler degrees) and scale", OpKind.EDIT,
        listOf(
            sceneParam, entityParam,
            OpParam("position", OpParamType.STRING, required = false, doc = "x,y,z"),
            OpParam("rotation", OpParamType.STRING, required = false, doc = "x,y,z Euler degrees"),
            OpParam("scale", OpParamType.STRING, required = false, doc = "x,y,z"),
        ),
    ) {
        override fun parse(args: OpArgs) = TransformEdit(
            args.target(),
            args.json("position")?.let { vector(it, "position") },
            args.json("rotation")?.let { vector(it, "rotation") },
            args.json("scale")?.let { vector(it, "scale") },
        )

        override fun run(session: EditorSession, args: TransformEdit): OpResult {
            val entries = args.entries.ifEmpty {
                val target = args.target ?: throw OpFailure("$id needs an entity")
                val scene = target.scene.resolve(session)
                val gameObject = target.resolve(session, scene).single()
                val current = gameObject.getComponent<Transform>() ?: throw OpFailure("'${gameObject.name}' has no Transform")
                val next = TransformCommand.snapshot(current).apply {
                    args.position?.let { translation.set(it) }
                    args.rotation?.let { rotation.set(it) }
                    args.scale?.let { scale.set(it) }
                }
                listOf(TransformCommand.Entry(gameObject, current, next))
            }
            session.execute(TransformCommand(entries))
            return OpResult.Ok()
        }
    }

    data class UiRect(
        val target: Targets,
        val values: Map<String, Float> = emptyMap(),
        val element: UIElementComponent? = null,
        val before: UiRectCommand.Rect? = null,
        val after: UiRectCommand.Rect? = null,
    )

    private val rectFields = listOf("x", "y", "width", "height", "pivotX", "pivotY", "anchorMinX", "anchorMinY", "anchorMaxX", "anchorMaxY")

    val setUiRect = object : Operation<UiRect>(
        "entity.setUiRect", "Sets a UI element's rect: position, size, pivot and anchors", OpKind.EDIT,
        listOf(sceneParam, entityParam) + rectFields.map { OpParam(it, OpParamType.FLOAT, required = false, doc = "Unchanged when absent") },
    ) {
        override fun parse(args: OpArgs) = UiRect(
            args.target(),
            rectFields.mapNotNull { f -> args.json(f)?.let { f to args.float(f, 0f) } }.toMap(),
        )

        override fun run(session: EditorSession, args: UiRect): OpResult {
            val scene = args.target.scene.resolve(session)
            val gameObject = args.target.resolve(session, scene).single()
            val element = args.element ?: gameObject.getComponent<UIElementComponent>()
                ?: throw OpFailure("'${gameObject.name}' has no UI element")
            val before = args.before ?: UiRectCommand.Rect.of(element)
            val after = args.after ?: before.with(args.values)
            if (after == before) return OpResult.Ok()
            session.execute(UiRectCommand(gameObject, element, before, after))
            return OpResult.Ok()
        }
    }

    val all: List<Operation<*>> = listOf(
        create, createPrimitive, createLight, createUi, duplicate, delete, reparent, reorder, rename, setTag,
        setEnabled, setVisible, setLocked, transform, setUiRect,
    )

    private fun executeEach(
        session: EditorSession,
        key: String,
        name: String,
        objects: List<GameObject>,
        scene: Scene,
        selectAfter: ((List<Command>) -> List<GameObject>)? = null,
        step: (GameObject) -> Command?,
    ): Command? = commandForEach(key, name, objects, scene, selectAfter, step)?.also { session.execute(it) }

    private fun UiRectCommand.Rect.with(v: Map<String, Float>) = UiRectCommand.Rect(
        v["x"] ?: x, v["y"] ?: y, v["width"] ?: width, v["height"] ?: height, v["pivotX"] ?: pivotX, v["pivotY"] ?: pivotY,
        v["anchorMinX"] ?: anchorMinX, v["anchorMinY"] ?: anchorMinY, v["anchorMaxX"] ?: anchorMaxX, v["anchorMaxY"] ?: anchorMaxY,
    )

    internal fun vector(json: JsonElement, name: String): Vector3f {
        val values = when (json) {
            is JsonArray -> json.map { (it as? JsonPrimitive)?.doubleOrNull?.toFloat() }
            is JsonPrimitive -> json.content.split(',').map { it.trim().toFloatOrNull() }
            else -> null
        }
        val numbers = values?.filterNotNull().orEmpty()
        if (values?.size != 3 || numbers.size != 3) throw OpFailure("'$name' must be x,y,z")
        return Vector3f(numbers[0], numbers[1], numbers[2])
    }

    private inline fun <reified E : Enum<E>> enumArg(value: String, name: String): E =
        enumValues<E>().firstOrNull { it.name.equals(value.replace('-', '_'), ignoreCase = true) }
            ?: throw OpFailure("'$name' must be one of ${enumValues<E>().joinToString { it.name }}")

    private fun displayName(e: Enum<*>) = e.name.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
}
