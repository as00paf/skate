package com.pafoid.skate.editor.commands

import com.pafoid.skate.engine.ecs.components.Component
import java.lang.reflect.Field

interface EditsComponentFields {
    data class EditedField(val component: Component, val field: Field, val keys: Set<String>? = null)

    fun editedFields(): List<EditedField>
}
