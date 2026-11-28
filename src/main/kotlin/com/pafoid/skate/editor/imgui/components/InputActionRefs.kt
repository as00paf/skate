package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.ui.windows.ActionBindingsModel
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionOrigin
import com.pafoid.skate.engine.input.InputActionRef
import java.lang.reflect.Field

/** Pure logic of input action reference fields (INP-12): which fields are refs, the picker list, unknown ids. */
object InputActionRefs {

    /** One picker row: the stored [id], the shown [name], and its [context] / [category] for grouping. */
    data class Entry(val id: String, val name: String, val context: String, val category: String, val origin: ActionOrigin) {
        /** Row text: the name, plus the id when the name hides it. */
        val label: String get() = if (name == id) id else "$name ($id)"
    }

    fun isInputActionRef(field: Field): Boolean = field.isAnnotationPresent(InputActionRef::class.java)

    /**
     * Picker entries for [definitions]: grouped by context (built-in contexts first, like Key Bindings), then by
     * category, then by shown name. [translate] returns a translation key's text, or null when the key is missing.
     */
    fun entries(definitions: Collection<ActionDefinition>, translate: (String) -> String?): List<Entry> =
        definitions
            .sortedWith(
                compareBy<ActionDefinition>({ it.context.displayOrder }, { it.context.id }, { it.category.lowercase() })
                    .thenBy { ActionBindingsModel.actionName(it, translate).lowercase() }
                    .thenBy { it.id },
            )
            .map { Entry(it.id, ActionBindingsModel.actionName(it, translate), it.context.id, it.category, it.origin) }

    /** Entries whose name or id contains [filter] (case-insensitive); all of them for a blank filter. */
    fun filter(entries: List<Entry>, filter: String): List<Entry> {
        val f = filter.trim()
        if (f.isEmpty()) return entries
        return entries.filter { it.name.contains(f, ignoreCase = true) || it.id.contains(f, ignoreCase = true) }
    }

    /** True when [id] should be flagged: set, and not an action the map knows. An empty id means "no action". */
    fun isUnknown(id: String?, knownIds: Set<String>): Boolean = !id.isNullOrEmpty() && id !in knownIds
}
