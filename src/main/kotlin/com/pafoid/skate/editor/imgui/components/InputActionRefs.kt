package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.ui.windows.input.ActionBindingsModel
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionOrigin
import com.pafoid.skate.engine.input.InputActionRef
import com.pafoid.skate.engine.input.ProjectActionSet
import java.lang.reflect.Field

object InputActionRefs {

    data class Entry(
        val id: String,
        val name: String,
        val context: String,
        val category: String,
        val origin: ActionOrigin,
        val contextLabel: String = context,
        val categoryLabel: String = category,
    ) {
        val label: String get() = if (name == id) id else "$name ($id)"

        val where: String get() = "$contextLabel / $categoryLabel"
    }

    fun isInputActionRef(field: Field): Boolean = field.isAnnotationPresent(InputActionRef::class.java)

    /**
     * Picker entries for [definitions]: grouped by context (built-in contexts first, like Key Bindings), then by
     * category, then by shown name.
     */
    fun entries(definitions: Collection<ActionDefinition>, translate: (String) -> String?, project: ProjectActionSet? = null): List<Entry> =
        definitions
            .sortedWith(
                compareBy<ActionDefinition>({ it.context.displayOrder }, { it.context.id }, { it.category.lowercase() })
                    .thenBy { ActionBindingsModel.actionName(it, translate).lowercase() }
                    .thenBy { it.id },
            )
            .map {
                Entry(
                    it.id, ActionBindingsModel.actionName(it, translate), it.context.id, it.category, it.origin,
                    ActionBindingsModel.contextLabel(it.context, translate, project),
                    ActionBindingsModel.categoryLabel(it.category, translate),
                )
            }

    fun filter(entries: List<Entry>, filter: String): List<Entry> {
        val f = filter.trim()
        if (f.isEmpty()) return entries
        return entries.filter { it.name.contains(f, ignoreCase = true) || it.id.contains(f, ignoreCase = true) }
    }

    /** True when [id] should be flagged: set, and not an action the map knows. An empty id means "no action". */
    fun isUnknown(id: String?, knownIds: Set<String>): Boolean = !id.isNullOrEmpty() && id !in knownIds
}
