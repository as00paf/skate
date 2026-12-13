package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.removeComponent
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import java.lang.reflect.Field
import kotlin.reflect.KClass

/** Builds the tree from a flat list of `(depth, title)` pairs, where depth 1 is a top-level node. */
class ComponentClipboard(
    private val json: () -> Json,
    private val resolve: (GameObject) -> Unit = {},
) {
    private var copied: Pair<KClass<out Component>, String>? = null

    val type: KClass<out Component>? get() = copied?.first

    fun copy(component: Component): Boolean =
        runCatching { json().encodeToString(SERIALIZER, component) }
            .onSuccess { copied = component::class to it }
            .isSuccess

    fun canPasteValues(target: Component): Boolean = type == target::class

    fun canPasteAsNew(target: GameObject): Boolean {
        val t = type ?: return false
        return target.components.none { it::class == t } && SceneComponent::class.java.isAssignableFrom(t.java) == (target is Scene)
    }

    fun instance(): Component? {
        val text = copied?.second ?: return null
        val component = runCatching { json().decodeFromString(SERIALIZER, text) }.getOrNull() ?: return null
        val holder = if (component is SceneComponent) Scene("clipboard") else GameObject("clipboard")
        holder.attachComponent(component)
        runCatching { resolve(holder) }
        holder.removeComponent(component)
        return component
    }

    fun valueChanges(target: Component): Map<Field, Change>? {
        if (!canPasteValues(target)) return null
        val source = instance() ?: return null
        return pasteChanges(target, source)
    }

    companion object {
        private val SERIALIZER = PolymorphicSerializer(Component::class)

        private val KEPT = setOf("name")

        /**
         * Every saved field of [source] that differs on [target]: values are copied; objects (lists, materials,
         * models, nested settings) are taken from [source], a fresh component nothing else holds.
         */
        fun pasteChanges(target: Component, source: Component): Map<Field, Change> =
            ComponentValues.fields(target.javaClass).filter { it.name !in KEPT }.mapNotNull { f ->
                val before = freeze(f.get(target))
                val after = freeze(f.get(source))
                if (before == after) null else f to Change(before, after)
            }.toMap()

        /** A list is refilled in place on write, so its contents are kept in a list of their own. */
        private fun freeze(value: Any?): Any? = when {
            ComponentValues.isValue(value) -> ComponentValues.copy(value)
            value is List<*> -> ArrayList(value)
            else -> value
        }
    }
}
