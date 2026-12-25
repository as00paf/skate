package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ui.UIElementComponent

class UiRectCommand private constructor(
    gameObject: GameObject,
    element: ComponentRef<UIElementComponent>,
    before: UiRectCommand.Rect,
    after: UiRectCommand.Rect,
) : SetValueCommand<UiRectCommand.Rect>(before, after, { gameObject.name }, { it.applyTo(element.get()) }) {
    constructor(gameObject: GameObject, element: UIElementComponent, before: Rect, after: Rect) :
        this(gameObject, ComponentRef(element), before, after)

    data class Rect(
        val x: Float, val y: Float, val width: Float, val height: Float,
        val pivotX: Float = 0f, val pivotY: Float = 0f,
        val anchorMinX: Float = 0f, val anchorMinY: Float = 0f, val anchorMaxX: Float = 0f, val anchorMaxY: Float = 0f,
    ) {
        fun applyTo(e: UIElementComponent) {
            e.x = x; e.y = y; e.width = width; e.height = height
            e.pivotX = pivotX; e.pivotY = pivotY
            e.anchors(anchorMinX, anchorMinY, anchorMaxX, anchorMaxY)
        }

        companion object {
            fun of(e: UIElementComponent) = Rect(
                e.x, e.y, e.width, e.height, e.pivotX, e.pivotY, e.anchorMinX, e.anchorMinY, e.anchorMaxX, e.anchorMaxY,
            )
        }
    }
}
