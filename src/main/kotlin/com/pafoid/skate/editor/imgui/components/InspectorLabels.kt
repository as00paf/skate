package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.getCachedFields
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.lang.reflect.Field
import java.util.WeakHashMap

internal object InspectorLabels {
    val AXES = arrayOf("X", "Y", "Z")

    private val VECTOR_KEYS = setOf("x", "y", "z", "w")

    private class Shared(val locale: String, val lengths: Map<String, Int>)

    private val shared = WeakHashMap<Class<*>, Shared>()

    fun isAxis(owner: Class<*>, field: Field): Boolean =
        field.name == "axis" && Collider3D::class.java.isAssignableFrom(owner)

    fun title(strings: StringManager, component: Component): String {
        val key = ComponentRegistry.nameKey(component::class)
        return if (strings.hasString(key)) strings.getString(key) else component.name
    }

    fun sharedPrefix(strings: StringManager, type: Class<*>, field: String): Int {
        val locale = strings.locale
        val known = shared[type]?.takeIf { it.locale == locale }
            ?: Shared(locale, prefixes(strings, type)).also { shared[type] = it }
        return known.lengths[field] ?: 0
    }

    private fun prefixes(strings: StringManager, type: Class<*>): Map<String, Int> {
        val fields = getCachedFields(type).toSet() intersect FieldKind.savedFields(type).toSet()
        val labels = fields.associate { it.name to ModuleComponents.fieldLabel(strings, type, it.name) }
        val longest = longestSharedPrefixes(labels.values.toList())
        return labels.keys.zip(longest).toMap()
    }

    fun longestSharedPrefixes(labels: List<String>): List<Int> = labels.mapIndexed { i, label ->
        labels.filterIndexed { j, _ -> j != i }.maxOfOrNull { label.commonPrefixWith(it).length } ?: 0
    }

    fun override(strings: StringManager, key: String, plain: String): String {
        val (path, component, property) = PrefabOverrideKey.parse(key)
        val change = PrefabOverrideKey.changeOf(key)
        if (component == PrefabOverrideKey.CHILD || change == PrefabOverrideKey.Change.REORDERED) return plain
        val objectKey = PrefabOverrideKey.of(path, PrefabOverrideKey.OBJECT, PrefabOverrideKey.REMOVED)
        val objects = PrefabOverrideKey.label(objectKey)
        val type = component.substringBefore('#')
        val ordinal = component.removePrefix(type).takeUnless { it == "#0" }.orEmpty()
        val typeName = when (component) {
            PrefabOverrideKey.OBJECT -> ""
            else -> shown(strings, "component.$type", type) + ordinal
        }
        val field = when (change) {
            PrefabOverrideKey.Change.VALUE -> shown(strings, "component.$type.$property", property)
            else -> ""
        }
        return listOf(objects, typeName, field).filter { it.isNotEmpty() }.joinToString(" › ")
    }

    private fun shown(strings: StringManager, key: String, name: String): String =
        if (strings.hasString(key)) strings.getString(key) else ModuleComponents.humanize(name)

    fun jsonOrNone(value: Any?): String = json(value as? JsonElement ?: JsonNull)

    fun json(value: JsonElement): String = when (value) {
        JsonNull -> "-"
        is JsonPrimitive -> value.content
        is JsonArray -> value.joinToString(", ") { json(it) }
        is JsonObject -> if (value.isNotEmpty() && VECTOR_KEYS.containsAll(value.keys)) {
            value.values.joinToString(", ") { json(it) }
        } else {
            value.entries.joinToString(", ") { (name, item) -> "${ModuleComponents.humanize(name)}: ${json(item)}" }
        }
    }
}
