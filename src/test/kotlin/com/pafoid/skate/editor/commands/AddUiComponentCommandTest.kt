package com.pafoid.skate.editor.commands

import com.pafoid.skate.editor.commands.objects.AddComponentCommand
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AddUiComponentCommandTest {
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    private fun add(go: GameObject, create: () -> Component) =
        AddComponentCommand(go, create, logger).also { it.execute() }

    @Test
    fun AddButtonToPlainObject_AddsRectAndCanvas_UndoRemovesAll() {
        val go = GameObject("Empty").apply { addComponent(Transform()) }
        val cmd = add(go, ::UIButtonComponent)

        assertNotNull(go.getComponent<UIButtonComponent>())
        assertNotNull(go.getComponent<UIElementComponent>())
        assertNotNull(go.getComponent<UICanvasComponent>())

        cmd.undo()
        assertEquals(1, go.components.size)
        assertNull(go.getComponent<UIElementComponent>())
        assertNull(go.getComponent<UICanvasComponent>())
    }

    @Test
    fun AddCanvasThenButton_ButtonOnlyAddsRect() {
        val go = GameObject("Empty")
        add(go, ::UICanvasComponent)
        assertNull(go.getComponent<UIElementComponent>())

        val cmd = add(go, ::UIButtonComponent)
        assertNotNull(go.getComponent<UIElementComponent>())

        cmd.undo()
        assertNull(go.getComponent<UIElementComponent>())
        assertNotNull(go.getComponent<UICanvasComponent>())
    }

    @Test
    fun AddButtonUnderCanvasParent_DoesNotAddSecondCanvas() {
        val canvas = GameObject("Canvas")
        add(canvas, ::UICanvasComponent)
        val child = GameObject("Child")
        canvas.addChild(child)

        add(child, ::UIButtonComponent)

        assertNotNull(child.getComponent<UIElementComponent>())
        assertNull(child.getComponent<UICanvasComponent>())
    }
}
