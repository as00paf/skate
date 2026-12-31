package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File

class Ref<out T>(private val find: (EditorSession) -> T) {
    fun resolve(session: EditorSession): T = find(session)

    companion object {
        fun <T> live(value: T): Ref<T> = Ref { value }
    }
}

data class ComponentEdit<C, S>(val target: Ref<C>, val settings: (EditorSession, C) -> S)

internal object OpTargets {
    val SCENE = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")
    val ENTITY = OpParam("entity", OpParamType.ENTITY, required = true, doc = "Entity path, Parent/Child")

    fun entityRef(args: OpArgs): Ref<GameObject> {
        val scene = args.string("scene")
        val path = args.string("entity")
        return Ref { it.entity(it.scene(scene), path) }
    }

    fun oneEntity(args: OpArgs): Ref<List<GameObject>> = entityRef(args).let { one -> Ref { listOf(one.resolve(it)) } }

    inline fun <reified C : Component> componentRef(args: OpArgs, name: String? = null): Ref<C> {
        val entity = entityRef(args)
        val type = C::class.simpleName
        return Ref { session ->
            val go = entity.resolve(session)
            val found = if (name == null) go.getComponent<C>() else go.components.filterIsInstance<C>().firstOrNull { it.name == name }
            found ?: throw OpFailure("'${go.name}' has no $type${name?.let { " named '$it'" }.orEmpty()}")
        }
    }

    fun <T> decode(value: JsonElement, name: String, serializer: KSerializer<T>, with: Json = Json): T = try {
        with.decodeFromJsonElement(serializer, value)
    } catch (e: IllegalArgumentException) {
        throw OpFailure("'$name' is not valid: ${e.message}")
    }

    fun patch(args: OpArgs, name: String): JsonObject =
        args.json(name) as? JsonObject ?: throw OpFailure("'$name' must be an object of field values")

    fun <C : Component> patched(session: EditorSession, component: C, serializer: KSerializer<C>, patch: JsonObject): C {
        val format = session.engine.serializer.json
        val current = format.encodeToJsonElement(serializer, component).jsonObject
        patch.keys.firstOrNull { it !in current }?.let { throw OpFailure("${component::class.simpleName} has no field '$it'") }
        val resolved = session.engine.serializer.assetPaths.editedJson(patch) as JsonObject
        return decode(JsonObject(current + resolved), "fields", serializer, format)
    }

    fun projectFile(session: EditorSession, path: String): File {
        val file = File(path)
        return (if (file.isAbsolute) file else File(session.project.getProjectDirectory(), path)).absoluteFile
    }
}
