package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.editor.commands.objects.UiRectCommand
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.ui.UIElementComponent

sealed class TransformAction(eventName: String) : Event(eventName) {
    data class Edited(val entry: TransformCommand.Entry, val mirrors: List<TransformCommand.Entry> = emptyList()) : TransformAction("transform.edited")

    /** A gizmo drag ended: the objects already moved, from each entry's old to its new transform. */
    data class Dragged(val entries: List<TransformCommand.Entry>) : TransformAction("transform.dragged")

    /** A UI rect drag ended: [element] already has the [after] rect. */
    data class UiRectEdited(
        val gameObject: GameObject,
        val element: UIElementComponent,
        val before: UiRectCommand.Rect,
        val after: UiRectCommand.Rect,
    ) : TransformAction("transform.ui_rect_edited")
}
