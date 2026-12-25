package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.serializerOrNull
import java.util.Collections
import java.util.IdentityHashMap

internal class AssetPathRewriter(
    private val target: (String) -> String?,
    private val onModel: (`3dModel`, String) -> `3dModel`,
    private val onTexture: (Texture, String) -> Texture,
) {
    private val visited: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())
    private val serializable = HashMap<Class<*>, Boolean>()

    fun rewrite(gameObject: GameObject) {
        gameObject.components.forEach { if (it is PrefabInstance) rewriteOverrides(it) else rewriteFields(it) }
        gameObject.children.forEach(::rewrite)
    }

    private fun rewriteOverrides(instance: PrefabInstance) = instance.overrides.entries.forEach { override ->
        val property = PrefabOverrideKey.parse(override.key).third
        val rewritten = AssetPaths.rewrite(JsonObject(mapOf(property to override.value))) { target(it) ?: it }
        override.setValue((rewritten as JsonObject).getValue(property))
    }

    private fun rewriteFields(owner: Any) {
        if (!visited.add(owner)) return
        ComponentValues.fields(owner.javaClass).filterNot { it.type.isPrimitive }.forEach { field ->
            val value = field.get(owner)
            val next = value?.let { rewritten(it, named = field.name in AssetPaths.PATH_KEYS) }
            if (next !== value) field.set(owner, next)
        }
    }

    private fun rewritten(value: Any, named: Boolean): Any = when (value) {
        is String -> target(value).takeIf { named } ?: value
        is `3dModel` -> target(value.path)?.let { onModel(value, it) } ?: value
        is Texture -> value.filePath?.let(target)?.let { onTexture(value, it) } ?: value
        is List<*> -> rewrittenList(value, named)
        else -> value.also(::rewriteInside)
    }

    private fun rewriteInside(value: Any) {
        when (value) {
            is GameObject, is Component -> Unit
            is Map<*, *> -> value.values.filterNotNull().forEach { rewritten(it, named = false) }
            else -> if (isSerializable(value.javaClass)) rewriteFields(value)
        }
    }

    private fun rewrittenList(list: List<*>, named: Boolean): List<*> {
        if (list.firstOrNull() is Number) return list
        val next = list.map { item -> item?.let { rewritten(it, named) } }
        return if (next.indices.all { next[it] === list[it] }) list else next.toMutableList()
    }

    private fun isSerializable(type: Class<*>): Boolean = serializable.getOrPut(type) {
        !type.isEnum && BUILT_IN.none(type.name::startsWith) &&
            runCatching { serializerOrNull(type) }.getOrNull() != null
    }

    private companion object {
        val BUILT_IN = listOf("java.", "kotlin", "org.joml.")
    }
}
