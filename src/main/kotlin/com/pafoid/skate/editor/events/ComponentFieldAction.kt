package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.events.Event
import java.lang.reflect.Field

sealed class ComponentFieldAction(eventName: String) : Event(eventName) {
    data class Edited(
        val component: Component,
        val changes: Map<Field, EditComponentFieldsCommand.Change>,
        val mirrors: List<Pair<Component, Map<Field, EditComponentFieldsCommand.Change>>> = emptyList(),
    ) : ComponentFieldAction("component.fields.edited")

    data class Reset(val component: Component) : ComponentFieldAction("component.reset")

    data class Set(val component: Component, val field: Field, val value: Any?) : ComponentFieldAction("component.field.set")
}
