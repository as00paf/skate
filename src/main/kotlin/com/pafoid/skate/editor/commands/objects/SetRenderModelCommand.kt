package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.components.RenderComponent

class SetRenderModelCommand(component: RenderComponent, model: `3dModel`?) :
    SetValueCommand<`3dModel`?>(component.model, model, { component.gameObject?.name }, { component.model = it }) {
    override val isNoOp: Boolean get() = before === after || (before != null && after != null && before.path == after.path)
}
