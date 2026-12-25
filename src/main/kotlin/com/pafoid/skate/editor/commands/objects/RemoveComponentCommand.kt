package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.removeComponent

class RemoveComponentCommand(component: Component) : Command {
    private val target = ComponentRef(component)
    private var removed: Component = component
    private var index = -1

    override fun execute() {
        val component = target.get()
        val owner = component.gameObject ?: return
        removed = component
        index = owner.components.indexOfFirst { it === component }
        owner.removeComponent(component)
    }

    override fun undo() {
        val owner = removed.gameObject ?: return
        owner.attachComponent(removed, index)
        removed.init(owner)
    }

    override fun getDisplayName(): String = "Remove Component"

    override fun getTargetName(): String? = removed.gameObject?.name
}
