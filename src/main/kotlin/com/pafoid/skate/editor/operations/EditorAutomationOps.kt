package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.systems.EditorResources
import com.pafoid.skate.editor.ui.actions.ActionCatalog
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Editor-level actions as a user does them (CLI-20): select objects, then edit the selection as the inspector does.
 * The selection is the scene's own (the editor's Hierarchy and viewport show it); the edits are the inspector's
 * commands, so undo, redo and save behave as for a user. Headless, so a JSONL batch runs them in CI.
 */
object EditorAutomationOps {
    private val sceneParam =
        OpParam("scene", OpParamType.STRING, required = false, doc = "Scene name; default the open (current) scene")

    private fun EditorSession.sceneOrCurrent(name: String?): Scene =
        name?.let(::scene) ?: engine.sceneManager.currentScene ?: throw OpFailure("No scene is open")

    private fun selection(session: EditorSession, scene: Scene) = buildJsonObject {
        put("scene", scene.name)
        put("selection", buildJsonArray {
            scene.selectedGameObjects.forEach { add(JsonPrimitive(session.pathOf(it))) }
        })
    }

    private fun hasNo(go: GameObject, component: String): OpFailure {
        val has = go.components.joinToString { it::class.simpleName.orEmpty() }
        return OpFailure("No component '$component' on '${go.name}' (has: $has)")
    }

    enum class SelectMode { REPLACE, ADD, REMOVE }

    data class Select(val scene: String?, val paths: List<String>, val mode: SelectMode)

    private fun paths(json: JsonElement): List<String> {
        val array = json as? JsonArray ?: throw OpFailure("'entities' must be an array of paths")
        return array.map { item ->
            (item as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw OpFailure("'entities' holds paths")
        }
    }

    val select = object : Operation<Select>(
        "editor.select",
        "Selects objects in a scene, as a click in the Hierarchy does; the last one is the primary " +
            "(the inspector's). No entity with mode replace clears the selection. Returns the selection",
        OpKind.QUERY,
        listOf(
            sceneParam,
            OpParam("entity", OpParamType.ENTITY, required = false, doc = "Object path, Parent/Child"),
            OpParam("entities", OpParamType.JSON, required = false, doc = "Several object paths, [\"A\", \"B/C\"]"),
            OpParam("mode", OpParamType.STRING, required = false, doc = "replace (default), add or remove"),
        ),
    ) {
        override fun parse(args: OpArgs): Select {
            val mode = args.optString("mode")?.let { raw ->
                SelectMode.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                    ?: throw OpFailure("'mode' must be replace, add or remove")
            } ?: SelectMode.REPLACE
            val paths = listOfNotNull(args.optString("entity")) + args.json("entities")?.let(::paths).orEmpty()
            if (paths.isEmpty() && mode != SelectMode.REPLACE) {
                throw OpFailure("$id with mode ${mode.name.lowercase()} needs 'entity' or 'entities'")
            }
            return Select(args.optString("scene"), paths, mode)
        }

        override fun run(session: EditorSession, args: Select): OpResult {
            val scene = session.sceneOrCurrent(args.scene)
            // Resolved first: a bad path changes nothing.
            val objects = args.paths.map { session.entity(scene, it) }
            when (args.mode) {
                SelectMode.REPLACE -> scene.setSelection(objects)
                SelectMode.ADD -> objects.forEach(scene::addToSelection)
                SelectMode.REMOVE -> objects.forEach(scene::removeFromSelection)
            }
            return OpResult.Ok(selection(session, scene))
        }
    }

    data class InspectorSet(val scene: String?, val component: String, val fields: JsonObject)

    private val transformFields = listOf("translation", "rotation", "scale")

    val inspectorSet = object : Operation<InspectorSet>(
        "editor.inspector.set",
        "Sets fields of a component of the selected objects, as the inspector does: the primary object's component " +
            "and the same component on the other selected objects, in one undo step. Values as entity.get shows " +
            "them; Transform takes translation, rotation (Euler degrees) and scale as x,y,z",
        OpKind.EDIT,
        listOf(
            sceneParam,
            OpParam(
                "component", OpParamType.COMPONENT, required = true,
                doc = "Component type (Transform, BoxCollider3D) or the component's name",
            ),
            OpParam("fields", OpParamType.JSON, required = true, doc = "{\"field\": value, ...}"),
        ),
    ) {
        override fun parse(args: OpArgs): InspectorSet {
            val fields = args.json("fields") as? JsonObject ?: throw OpFailure("'fields' must be an object")
            if (fields.isEmpty()) throw OpFailure("'fields' is empty")
            return InspectorSet(args.optString("scene"), args.string("component"), fields)
        }

        override fun run(session: EditorSession, args: InspectorSet): OpResult {
            val scene = session.sceneOrCurrent(args.scene)
            val selected = scene.selectedGameObjects
            val primary = selected.lastOrNull()
                ?: throw OpFailure("Nothing is selected in '${scene.name}': run editor.select first")
            // The primary first, as the inspector shows it; the others follow when they have the component too.
            val objects = listOf(primary) + selected.dropLast(1)
            val changed = if (args.component == Transform::class.simpleName) {
                setTransform(session, objects, args.fields)
            } else {
                setFields(session, scene, objects, args.component, args.fields)
            }
            if (changed) scene.isDirty = true
            return OpResult.Ok(buildJsonObject {
                put("changed", changed)
                put("objects", objects.size)
            })
        }
    }

    /** [objects]: the primary first. */
    private fun setTransform(session: EditorSession, objects: List<GameObject>, fields: JsonObject): Boolean {
        fields.keys.firstOrNull { it !in transformFields }?.let {
            throw OpFailure("Transform has no field '$it' (fields: ${transformFields.joinToString()})")
        }
        val values = fields.mapValues { (name, value) -> EntityOps.vector(value, name) }
        if (objects.first().getComponent<Transform>() == null) throw hasNo(objects.first(), "Transform")
        val entries = objects.mapNotNull { go ->
            val current = go.getComponent<Transform>() ?: return@mapNotNull null
            val next = TransformCommand.snapshot(current).apply {
                values["translation"]?.let { translation.set(it) }
                values["rotation"]?.let { rotation.set(it) }
                values["scale"]?.let { scale.set(it) }
            }
            val same = next.translation == current.translation && next.rotation == current.rotation &&
                next.scale == current.scale
            if (same) null else TransformCommand.Entry(go, current, next)
        }
        if (entries.isEmpty()) return false
        session.execute(TransformCommand(entries))
        return true
    }

    /** [objects]: the primary first. */
    private fun setFields(
        session: EditorSession,
        scene: Scene,
        objects: List<GameObject>,
        component: String,
        fields: JsonObject,
    ): Boolean {
        if (ComponentOps.find(objects.first(), component) == null) throw hasNo(objects.first(), component)
        val commands: List<Command> = objects.mapNotNull { go ->
            val target = ComponentOps.find(go, component) ?: return@mapNotNull null
            EditComponentFieldsCommand(target, ComponentOps.changes(session, target, fields)).takeUnless { it.isNoOp }
        }
        when (commands.size) {
            0 -> return false
            1 -> session.execute(commands.single())
            else -> session.execute(
                CompositeCommand("command.CompositeCommand.edit", "Edit", commands.map { c -> { c } }, scene),
            )
        }
        return true
    }

    data class Play(val run: QueryOps.Run)

    val play = object : Operation<Play>(
        "editor.play",
        "Enters Play on the open scene (or 'scene'), as the editor's Play button does, runs it for 'frames' fixed " +
            "frames and stops, returning with the edit state restored: the scene, its unsaved edits, the selection " +
            "and the undo history are as they were (reported under 'restored'). Edits made before it play. In the " +
            "editor window it plays through the editor's own Play ('player' editor; only scene, frames and dt " +
            "apply); otherwise it reports what scene.run reports",
        OpKind.QUERY,
        QueryOps.sceneRun.params,
    ) {
        override fun parse(args: OpArgs) = Play(QueryOps.sceneRun.parse(args))

        override fun run(session: EditorSession, args: Play): OpResult {
            val scene = session.sceneOrCurrent(args.run.scene)
            val before = EditState.of(session, scene)
            val host = session.uiHost
            val result = if (host == null) {
                QueryOps.sceneRun.run(session, args.run.copy(scene = scene.name))
            } else {
                if (scene !== session.engine.sceneManager.currentScene) {
                    throw OpFailure("The editor plays its current scene: '${scene.name}' is not the current one")
                }
                host.play(args.run.frames, args.run.dt)
                OpResult.Ok(buildJsonObject {
                    put("frames", args.run.frames)
                    put("dt", args.run.dt)
                    put("player", "editor")
                })
            }
            if (result !is OpResult.Ok) return result
            val after = EditState.of(session, session.scene(scene.name))
            if (after != before) throw OpFailure("Play changed the edit state of '${scene.name}'")
            return OpResult.Ok(
                buildJsonObject {
                    put("scene", scene.name)
                    result.data.jsonObject.forEach { (key, value) -> put(key, value) }
                    put("restored", true)
                },
                result.attachments,
                result.hasErrors,
            )
        }
    }

    /** What Play gives back: the selection (by path: Stop may rebuild the objects), dirty flag and history. */
    private data class EditState(val selection: List<String>, val dirty: Boolean, val undoCount: Int) {
        companion object {
            fun of(session: EditorSession, scene: Scene) = EditState(
                scene.selectedGameObjects.map(session::pathOf), scene.isDirty, session.undoRedo.getUndoCount(),
            )
        }
    }

    data class Action(val id: String, val args: JsonObject)

    private fun EditorSession.host(id: String): EditorUiHost =
        uiHost ?: throw OpFailure("$id needs the editor window; this session is headless (use entity.* and scene.*)")

    val action = object : Operation<Action>(
        "editor.action",
        "Runs an editor action by id, as a person does from a menu, the search palette, a shortcut or a toolbar " +
            "button: create.3d.cube, edit.undo, edit.delete (the selection), scene.save, play.toggle, " +
            "window.show {name}, viewport.frame_all, vcs.fetch... editor.actions lists them all with their " +
            "arguments. " +
            "View actions (windows, Play, camera, debug overlays) add no Undo entry. Needs the editor window: a CLI " +
            "or MCP session has none and fails",
        OpKind.EDIT,
        listOf(
            OpParam("id", OpParamType.STRING, required = true, doc = "action id, e.g. create.3d.cube"),
            OpParam(
                "args", OpParamType.JSON, required = false,
                doc = "the action's arguments, e.g. {\"name\":\"window.console\"}",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Action {
            val extra = args.json("args") ?: JsonObject(emptyMap())
            val obj = extra as? JsonObject ?: throw OpFailure("$id: 'args' must be an object")
            return Action(args.string("id").trim(), obj)
        }

        override fun run(session: EditorSession, args: Action): OpResult {
            session.host(id).action(args.id, args.args)
            return OpResult.Ok(buildJsonObject { put("action", args.id) })
        }
    }

    val actions = object : Operation<Unit>(
        "editor.actions",
        "Lists the editor's actions (what editor.action runs): id, label and label key, icon, search keywords, " +
            "default shortcut, arguments and, for a Create action, the operation it runs. Works headless (English " +
            "labels); with the editor window it also reports 'enabled', whether the action can run now",
        OpKind.QUERY,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult = OpResult.Ok(
            buildJsonArray {
                (session.uiHost?.actions() ?: ActionCatalog.list(englishStrings(session))).forEach { a ->
                    add(
                        buildJsonObject {
                            put("id", a.id)
                            put("label", a.label)
                            put("labelKey", a.labelKey)
                            if (a.icon.isNotEmpty()) put("icon", a.icon)
                            if (a.keywords.isNotEmpty()) {
                                put("keywords", JsonArray(a.keywords.map { JsonPrimitive(it) }))
                            }
                            a.enabled?.let { put("enabled", it) }
                            a.shortcut?.let { put("shortcut", it) }
                            if (a.params.isNotEmpty()) {
                                put("params", buildJsonObject { a.params.forEach { (k, v) -> put(k, v) } })
                            }
                            a.operation?.let { put("operation", it) }
                        },
                    )
                }
            },
        )
    }

    private fun englishStrings(session: EditorSession) =
        StringManager(session.engine.logger, "en").apply { loadStrings(EditorResources.path("strings")) }

    val shot = object : Operation<CaptureOps.Capture>(
        "editor.shot",
        "Writes a PNG of the open scene (or 'scene') as the game draws it, edits not yet saved included: the game " +
            "camera, or 'camera' / 'view'. 'frames' (default 1; 0 is the loaded state) simulates that many frames " +
            "first. Needs a display; " +
            "headless runs skip it. Same options and result as scene.capture, for one shot",
        OpKind.FILE,
        CaptureOps.capture.params.filter { it.name != "at" && it.name != "sheet" },
        needsDisplay = true,
    ) {
        override fun parse(args: OpArgs) = CaptureOps.capture.parse(args).copy(sheet = false)

        override fun run(session: EditorSession, args: CaptureOps.Capture): OpResult =
            CaptureOps.capture.run(session, args.copy(scene = session.sceneOrCurrent(args.scene).name))
    }

    val all: List<Operation<*>> = listOf(select, inspectorSet, action, actions, play, shot)
}
