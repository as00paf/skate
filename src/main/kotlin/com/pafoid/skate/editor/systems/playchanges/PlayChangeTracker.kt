package com.pafoid.skate.editor.systems.playchanges

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.commands.EditsComponentFields
import com.pafoid.skate.editor.commands.EditsComponentFields.EditedField
import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import java.lang.reflect.Field
import java.util.IdentityHashMap

data class PlayChange(
    val entity: String,
    val component: ComponentRef<Component>,
    val componentType: String,
    val field: Field,
    val key: String?,
    val editValue: Any?,
    val playValue: Any?,
) {
    val label: String get() = key ?: this.field.name
}

class PlayChangeTracker {
    private class Touched(var keys: MutableSet<String>?)

    private val touched = IdentityHashMap<Component, LinkedHashMap<Field, Touched>>()

    var isRecording: Boolean = false
        private set

    data class Slot(val guid: String, val entity: String, val type: Class<out Component>, val ordinal: Int)

    class Captured internal constructor(val slot: Slot, val field: Field, val keys: Set<String>?, val playValue: Any?)

    fun begin() {
        touched.clear()
        isRecording = true
    }

    fun clear() {
        touched.clear()
        isRecording = false
    }

    fun record(command: Command) {
        if (!isRecording) return
        when (command) {
            is CompositeCommand -> command.commands.forEach(::record)
            is EditsComponentFields -> command.editedFields().forEach(::touch)
        }
    }

    private fun touch(edit: EditedField) {
        val fields = touched.getOrPut(edit.component) { LinkedHashMap() }
        val existing = fields[edit.field]
        when {
            existing == null -> fields[edit.field] = Touched(edit.keys?.toMutableSet())
            edit.keys == null -> existing.keys = null
            else -> existing.keys?.addAll(edit.keys)
        }
    }

    fun markedNames(component: Component): Set<String> {
        val fields = touched[component] ?: return emptySet()
        return fields.flatMapTo(LinkedHashSet()) { (field, t) -> listOf(field.name) + t.keys.orEmpty() }
    }

    fun isMarked(component: Component, name: String): Boolean = name in markedNames(component)

    fun capture(): List<Captured> {
        val captured = touched.flatMap { (component, fields) ->
            val owner = component.gameObject ?: return@flatMap emptyList()
            val ordinal = owner.components.filter { it.javaClass == component.javaClass }
                .indexOfFirst { it === component }
            val slot = Slot(owner.guid, owner.name, component.javaClass, ordinal)
            fields.map { (field, t) -> Captured(slot, field, t.keys?.toSet(), valueOf(component, field)) }
        }
        clear()
        return captured
    }

    fun resolve(captured: List<Captured>, roots: List<GameObject>): List<PlayChange> = captured.flatMap { c ->
        val component = find(c.slot, roots) ?: return@flatMap emptyList()
        val edit = valueOf(component, c.field)
        val play = c.playValue
        val entity = component.gameObject?.name ?: c.slot.entity
        fun change(key: String?, before: Any?, after: Any?) =
            PlayChange(entity, ComponentRef(component), c.slot.type.simpleName, c.field, key, before, after)
        if (edit is Map<*, *> && play is Map<*, *>) {
            val keys = c.keys ?: (edit.keys + play.keys).map { it.toString() }
            keys.filter { edit[it] != play[it] }.map { change(it, edit[it], play[it]) }
        } else {
            if (edit == play) emptyList() else listOf(change(null, edit, play))
        }
    }

    companion object {
        fun valueOf(component: Component, field: Field): Any? {
            val raw = field.get(component)
            if (raw is Map<*, *> && raw.values.all(ComponentValues::isValue)) {
                return raw.entries.associateTo(LinkedHashMap()) { (k, v) -> k.toString() to ComponentValues.copy(v) }
            }
            return ComponentValues.capture(component, field)
        }

        private fun find(slot: Slot, roots: List<GameObject>): Component? {
            val owner = roots.firstNotNullOfOrNull { findByGuid(it, slot.guid) }
            return owner?.components?.filter { it.javaClass == slot.type }?.getOrNull(slot.ordinal)
        }

        private fun findByGuid(go: GameObject, guid: String): GameObject? =
            if (go.guid == guid) go else go.children.firstNotNullOfOrNull { findByGuid(it, guid) }
    }
}
