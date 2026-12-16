package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.ecs.components.Component

class RenameComponentCommand private constructor(ref: ComponentRef<Component>, newName: String, oldName: String) :
    SetValueCommand<String>(oldName, newName, { ref.get().name }, { ref.get().name = it }) {
    /** The component is found again by guid after a prefab instance rebuild. */
    constructor(component: Component, newName: String, oldName: String) : this(ComponentRef(component), newName, oldName)
}
