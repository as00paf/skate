package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.commands.objects.AddComponentCommand
import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.commands.objects.RemoveComponentCommand
import com.pafoid.skate.editor.commands.objects.RenameComponentCommand
import com.pafoid.skate.editor.commands.objects.ResetComponentCommand
import com.pafoid.skate.editor.commands.objects.SetComponentEnabledCommand
import com.pafoid.skate.editor.commands.objects.SetComponentFieldCommand
import com.pafoid.skate.editor.commands.render.DrawDistance
import com.pafoid.skate.editor.ui.windows.scene.AddableComponents
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.serializer
import java.lang.reflect.Field
import kotlin.reflect.KClass

/**
 * Adding, removing, renaming, enabling, editing and resetting components. The editor passes the objects it holds;
 * tools address an entity by scene and path, and a component by its type or its name.
 */
object ComponentOps {
    sealed interface Owner {
        fun resolve(session: EditorSession): GameObject
    }

    data class LiveOwner(val gameObject: GameObject) : Owner {
        override fun resolve(session: EditorSession) = gameObject
    }

    /** No [path]: the scene itself, which holds the scene components. */
    data class OwnerAt(val scene: String, val path: String?) : Owner {
        override fun resolve(session: EditorSession): GameObject {
            val root = session.scene(scene)
            return path?.let { session.entity(root, it) } ?: root
        }
    }

    sealed interface Target {
        fun resolve(session: EditorSession): Component
    }

    data class LiveComponent(val component: Component) : Target {
        override fun resolve(session: EditorSession) = component
    }

    /** The first component of type [name] (`BoxCollider3D`), else the first one named [name]. */
    data class ComponentAt(val owner: OwnerAt, val name: String) : Target {
        override fun resolve(session: EditorSession): Component {
            val go = owner.resolve(session)
            return find(go, name)
                ?: throw OpFailure("No component '$name' on '${go.name}' (has: ${go.components.joinToString { it::class.simpleName.orEmpty() }})")
        }
    }

    /** The first component of type [name] on [go], else the first one named [name]. */
    internal fun find(go: GameObject, name: String): Component? =
        go.components.firstOrNull { it::class.simpleName == name } ?: go.components.firstOrNull { it.name == name }

    private val sceneParam = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")
    private val entityParam = OpParam("entity", OpParamType.ENTITY, required = false, doc = "Entity path, Parent/Child; omit for the scene's own components")
    private val componentParam = OpParam("component", OpParamType.COMPONENT, required = true, doc = "Component type (BoxCollider3D) or the component's name")

    private fun OpArgs.owner() = OwnerAt(string("scene"), optString("entity"))
    private fun OpArgs.target() = ComponentAt(owner(), string("component"))

    private fun sceneOf(go: GameObject): Scene? = generateSequence(go) { it.parent }.filterIsInstance<Scene>().firstOrNull()

    private fun EditorSession.markDirty(scene: Scene?) {
        (scene ?: engine.sceneManager.currentScene)?.isDirty = true
    }

    /** [type] is known when a tool names it, and checked against the target; the editor's menus only offer fitting ones. */
    data class Add(
        val owner: Owner,
        val create: () -> Component,
        val type: KClass<out Component>? = null,
        val followUp: ((Component) -> Command?)? = null,
    )

    val add = object : Operation<Add>(
        "component.add", "Adds a component (and the components it requires) to an entity or a scene", OpKind.EDIT,
        listOf(sceneParam, entityParam, OpParam("type", OpParamType.COMPONENT, required = true, doc = "Component type, as in the Add Component menu (BoxCollider3D)")),
    ) {
        override fun parse(args: OpArgs): Add {
            val name = args.string("type")
            val entry = AddableComponents.all().firstOrNull { it.type.java.simpleName == name }
                ?: throw OpFailure("Unknown component type '$name'")
            return Add(args.owner(), entry.create, entry.type)
        }

        override fun run(session: EditorSession, args: Add): OpResult {
            val go = args.owner.resolve(session)
            args.type?.let { if (!AddableComponents.fits(it, go)) throw OpFailure("${it.simpleName} cannot be added to '${go.name}'") }
            // An ocean or a streamed terrain raises the draw distance to 4 km in the same undo step.
            val followUp = args.followUp ?: { added -> DrawDistance.afterAdding(added, listOf(DrawDistance.sceneCamera(sceneOf(go)))) }
            session.execute(AddComponentCommand(go, args.create, session.engine.logger, followUp))
            session.markDirty(sceneOf(go))
            return edited(true)
        }
    }

    val remove = object : Operation<Target>(
        "component.remove", "Removes a component from its entity", OpKind.EDIT, listOf(sceneParam, entityParam, componentParam),
    ) {
        override fun parse(args: OpArgs) = args.target()
        override fun run(session: EditorSession, args: Target): OpResult {
            val component = args.resolve(session)
            val scene = component.gameObject?.let(::sceneOf)
            session.execute(RemoveComponentCommand(component))
            session.markDirty(scene)
            return edited(true)
        }
    }

    data class Rename(val target: Target, val name: String)

    val rename = object : Operation<Rename>(
        "component.rename", "Renames a component", OpKind.EDIT,
        listOf(sceneParam, entityParam, componentParam, OpParam("name", OpParamType.STRING, required = true, doc = "The new name")),
    ) {
        override fun parse(args: OpArgs) = Rename(args.target(), args.string("name"))
        override fun run(session: EditorSession, args: Rename): OpResult {
            val component = args.target.resolve(session)
            if (component.name == args.name) return edited(false)
            session.execute(RenameComponentCommand(component, args.name, component.name))
            return edited(true)
        }
    }

    data class Enable(val target: Target, val enabled: Boolean)

    val setEnabled = object : Operation<Enable>(
        "component.setEnabled", "Enables or disables a component", OpKind.EDIT,
        listOf(sceneParam, entityParam, componentParam, OpParam("enabled", OpParamType.BOOL, required = true, doc = "true or false")),
    ) {
        override fun parse(args: OpArgs) = Enable(args.target(), args.bool("enabled", true))
        override fun run(session: EditorSession, args: Enable): OpResult {
            val component = args.target.resolve(session)
            if (component.enabled == args.enabled) return edited(false)
            session.execute(SetComponentEnabledCommand(component, args.enabled))
            return edited(true)
        }
    }

    sealed interface FieldEdit

    /** One inspector field set to [value]. */
    data class SetValue(val component: Component, val field: Field, val value: Any?) : FieldEdit

    /**
     * An inspector edit. [mirrors] are its copies on the other selected objects (the editor's multi-selection): the
     * edit and its copies are one undo step.
     */
    data class EditFields(
        val component: Component,
        val changes: Map<Field, Change>,
        val mirrors: List<Pair<Component, Map<Field, Change>>> = emptyList(),
    ) : FieldEdit

    /** Fields by name, each value in the scene file's form (as `entity.get` returns it). */
    data class SetJson(val target: Target, val fields: JsonObject) : FieldEdit

    val set = object : Operation<FieldEdit>(
        "component.set", "Sets component fields; each value is decoded as the scene file stores it", OpKind.EDIT,
        listOf(sceneParam, entityParam, componentParam, OpParam("fields", OpParamType.JSON, required = true, doc = "{\"field\": value, ...}, as entity.get shows them")),
    ) {
        override fun parse(args: OpArgs): FieldEdit {
            val fields = args.json("fields") as? JsonObject ?: throw OpFailure("'fields' must be an object")
            if (fields.isEmpty()) throw OpFailure("'fields' is empty")
            return SetJson(args.target(), fields)
        }

        override fun run(session: EditorSession, args: FieldEdit): OpResult = when (args) {
            is SetValue -> {
                val command = SetComponentFieldCommand(args.component, args.field, args.value)
                if (command.isNoOp) edited(false) else {
                    session.execute(command)
                    session.markDirty(ComponentValues.sceneOf(args.component))
                    edited(true)
                }
            }
            is EditFields -> editFields(session, args)
            is SetJson -> {
                val component = args.target.resolve(session)
                val command = EditComponentFieldsCommand(component, decode(session, component, args.fields))
                if (command.isNoOp) edited(false) else {
                    session.execute(command)
                    session.markDirty(ComponentValues.sceneOf(component))
                    edited(true)
                }
            }
        }
    }

    private fun editFields(session: EditorSession, args: EditFields): OpResult {
        val command = if (args.mirrors.isEmpty()) {
            EditComponentFieldsCommand(args.component, args.changes).takeUnless { it.isNoOp }
        } else {
            val steps = (listOf(args.component to args.changes) + args.mirrors)
                .map { (component, changes) -> { EditComponentFieldsCommand(component, changes) } }
            CompositeCommand("command.CompositeCommand.edit", "Edit", steps)
        }
        command?.let { session.execute(it) }
        return edited(command != null)
    }

    /** [fields] by name, each value in the scene file's form, as changes from [component]'s current values. */
    internal fun changes(session: EditorSession, component: Component, fields: JsonObject): Map<Field, Change> =
        decode(session, component, fields)

    private fun decode(session: EditorSession, component: Component, fields: JsonObject): Map<Field, Change> {
        val byName = ComponentValues.fields(component.javaClass).associateBy { it.name }
        val json = session.engine.serializer.json
        // Asset paths as a loaded scene holds them, so a value copied from entity.get is a no-op.
        val resolved = session.engine.serializer.assetPaths.absoluteJson(fields) as JsonObject
        return resolved.entries.associate { (name, value) ->
            val field = byName[name]
                ?: throw OpFailure("${component::class.simpleName} has no field '$name' (fields: ${byName.keys.sorted().joinToString()})")
            val serializer = json.serializersModule.serializer(field.genericType)
            val decoded: Any? = if (value is JsonNull) null else try {
                json.decodeFromJsonElement(serializer, value)
            } catch (e: SerializationException) {
                throw OpFailure("'$name' is not valid: ${e.message}")
            } catch (e: IllegalArgumentException) {
                throw OpFailure("'$name' is not valid: ${e.message}")
            }
            field to if (field.type == Material::class.java) {
                Change(field.get(component), (decoded as Material?)?.also { loadTextures(session, it) })
            } else {
                val isValue = decoded == null || ComponentValues.isValue(decoded)
                val after = if (isValue) {
                    decoded
                } else {
                    ComponentValues.Structure(json.encodeToString(serializer, decoded))
                }
                Change(ComponentValues.capture(component, field), after)
            }
        }
    }

    private fun loadTextures(session: EditorSession, material: Material) {
        val textures = with(material) {
            listOfNotNull(baseColorTexture, normalMap, metallicRoughnessTexture, aoTexture, emissiveTexture)
        }
        textures.forEach { texture ->
            texture.filePath?.let { texture.adopt(session.engine.assetsManager.getTexture(it)) }
        }
    }

    val reset = object : Operation<Target>(
        "component.reset", "Resets every field of a component to its default", OpKind.EDIT, listOf(sceneParam, entityParam, componentParam),
    ) {
        override fun parse(args: OpArgs) = args.target()
        override fun run(session: EditorSession, args: Target): OpResult {
            session.execute(ResetComponentCommand(args.resolve(session)))
            return edited(true)
        }
    }

    val all: List<Operation<*>> = listOf(add, remove, rename, setEnabled, set, reset)
}

