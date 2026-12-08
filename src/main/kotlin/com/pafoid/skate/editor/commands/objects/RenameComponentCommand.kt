package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.components.Component

class RenameComponentCommand(
    component: Component,
    private val newName: String,
    private val oldName: String
) : Command {
    private val componentRef = ComponentRef(component)
    /** ECS-34: found again by guid after a prefab instance rebuild. */
    private val component: Component get() = componentRef.get()
    override fun execute() {
        component.name = newName
    }

    override fun undo() {
        component.name = oldName
    }

    override fun getDisplayName(): String = "Rename ${component.name}"
    override fun getTargetName(): String? = component.name
}
