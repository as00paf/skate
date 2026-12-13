package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.editor.ui.handlers.MaterialActionHandler

sealed class MaterialAction(eventName: String) : Event(eventName) {
    class Edit(val material: Material, val before: MaterialState, val after: MaterialState, val targetName: String?) :
        MaterialAction("material.edit")

    class SetModel(val component: RenderComponent, val path: String) : MaterialAction("material.set_model")

    class CreateOverride(val component: RenderComponent) : MaterialAction("material.create_override")

    class RemoveOverride(val component: RenderComponent) : MaterialAction("material.remove_override")

    class SaveAs(val component: RenderComponent) : MaterialAction("material.save_as")

    class Save(val component: RenderComponent) : MaterialAction("material.save")

    class Load(val component: RenderComponent, val path: String? = null) : MaterialAction("material.load")

    class Unlink(val component: RenderComponent) : MaterialAction("material.unlink")
}
