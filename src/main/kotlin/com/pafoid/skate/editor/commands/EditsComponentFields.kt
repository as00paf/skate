package com.pafoid.skate.editor.commands

import com.pafoid.skate.engine.ecs.components.Component
import java.lang.reflect.Field

/** A command that writes saved component fields, so the editor can tell which fields an edit in Play touched. */
interface EditsComponentFields {
    /** [keys]: for a map field, the entries the command changes; null for the whole field. */
    data class EditedField(val component: Component, val field: Field, val keys: Set<String>? = null)

    fun editedFields(): List<EditedField>
}
