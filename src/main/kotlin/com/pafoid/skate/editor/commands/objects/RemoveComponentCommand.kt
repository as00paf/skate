package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.removeComponent

class RemoveComponentCommand(
    private var component: Component,
) : Command {
    private val target = ComponentRef(component)
    private val owner = component.gameObject
    private var index = -1

    override fun execute() {
        component = target.get()
        index = owner?.components?.indexOfFirst { it === component } ?: -1
        owner?.removeComponent(component)
    }

    override fun undo() {
        if (owner == null || index < 0) return
        owner.attachComponent(component, index)
        component.init(owner)
    }

    override fun getDisplayName(): String = "Remove Component"

    override fun getTargetName(): String? = owner?.name
}
