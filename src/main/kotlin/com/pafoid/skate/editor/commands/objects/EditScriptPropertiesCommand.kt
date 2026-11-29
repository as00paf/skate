package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.components.ScriptComponent

/** Replaces a [ScriptComponent]'s parameter values (SCR-08) as one undoable step. */
class EditScriptPropertiesCommand(private val component: ScriptComponent, properties: Map<String, String>) : Command {
    private val before = LinkedHashMap(component.properties)
    private val after = LinkedHashMap(properties)

    val isNoOp: Boolean get() = before == after

    override fun execute() = apply(after)
    override fun undo() = apply(before)
    override fun getDisplayName(): String = "Edit Script Parameters"
    override fun getTargetName(): String? = component.gameObject?.name

    private fun apply(values: Map<String, String>) {
        component.properties.clear()
        component.properties.putAll(values)
    }
}
