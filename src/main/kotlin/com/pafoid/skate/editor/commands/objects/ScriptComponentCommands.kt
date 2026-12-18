package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.EditsComponentFields
import com.pafoid.skate.editor.commands.EditsComponentFields.EditedField
import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.ecs.components.ScriptComponent

class SetScriptPathCommand(component: ScriptComponent, path: String) :
    SetValueCommand<String>(component.path, path.trim(), { component.gameObject?.name }, { component.path = it })

class EditScriptPropertiesCommand(private val component: ScriptComponent, properties: Map<String, String>) :
    SetValueCommand<Map<String, String>>(
        LinkedHashMap(component.properties), LinkedHashMap(properties), { component.gameObject?.name },
        { values -> component.properties.clear(); component.properties.putAll(values) },
    ),
    EditsComponentFields {
    override fun editedFields(): List<EditedField> {
        val changed = (before.keys + after.keys).filterTo(LinkedHashSet()) { before[it] != after[it] }
        return listOf(EditedField(component, PROPERTIES, changed))
    }

    private companion object {
        val PROPERTIES = ScriptComponent::class.java.getDeclaredField("properties").apply { isAccessible = true }
    }
}
