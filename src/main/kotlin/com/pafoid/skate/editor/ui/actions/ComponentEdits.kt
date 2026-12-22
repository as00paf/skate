package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.operations.ComponentOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.engine.ecs.components.Component
import java.lang.reflect.Field

/** Inspector and gizmo field edits: each runs `component.set` (or `component.reset`) on the editor's session. */
object ComponentEdits {
    fun set(component: Component, field: Field, value: Any?): OpResult? =
        EditorViews.run(ComponentOps.set, ComponentOps.SetValue(component, field, value))

    /** [changes] on [component], and their copies on the other selected objects ([mirrors]), as one undo step. */
    fun edit(
        component: Component,
        changes: Map<Field, Change>,
        mirrors: List<Pair<Component, Map<Field, Change>>> = emptyList(),
    ): OpResult? = EditorViews.run(ComponentOps.set, ComponentOps.EditFields(component, changes, mirrors))

    fun reset(component: Component): OpResult? =
        EditorViews.run(ComponentOps.reset, ComponentOps.LiveComponent(component))
}
