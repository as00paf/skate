package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.components.RenderComponent

class SetRenderModelCommand(
    private val component: RenderComponent,
    private val model: `3dModel`?,
) : Command {
    private val before = component.model

    val isNoOp: Boolean get() = before === model || (before != null && model != null && before.path == model.path)

    override fun execute() {
        component.model = model
    }

    override fun undo() {
        component.model = before
    }

    override fun getDisplayName(): String = "Change Model"
    override fun getTargetName(): String? = component.gameObject?.name
}
