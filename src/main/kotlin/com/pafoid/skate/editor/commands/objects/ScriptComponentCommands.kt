package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.ecs.components.ScriptComponent

class SetScriptPathCommand(component: ScriptComponent, path: String) :
    SetValueCommand<String>(component.path, path.trim(), { component.gameObject?.name }, { component.path = it })

class EditScriptPropertiesCommand(component: ScriptComponent, properties: Map<String, String>) : SetValueCommand<Map<String, String>>(
    LinkedHashMap(component.properties), LinkedHashMap(properties), { component.gameObject?.name },
    { values -> component.properties.clear(); component.properties.putAll(values) },
)
