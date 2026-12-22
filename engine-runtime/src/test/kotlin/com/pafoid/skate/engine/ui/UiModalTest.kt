package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UiModalTest {
    @Test
    fun Panel_BuildsHiddenModalCanvasWithDimAndCentredVerticalPanel() {
        val root = UiModal.panel("Menu", 42, "Box", UiModalStyle(300f, 200f, 10f, 20f, 8f, dimAlpha = 0.45f)) {
            addChild(GameObject("Row"))
        }
        val canvas = requireNotNull(root.getComponent<UICanvasComponent>()) { "no canvas" }
        assertEquals(42, canvas.sortOrder)
        assertFalse(canvas.visible)
        assertTrue(canvas.modal)
        assertEquals(listOf("Dim", "Box"), root.children.map { it.name })
        assertEquals(0.45f, root.children[0].getComponent<UIImageComponent>()?.tint?.w)
        val box = root.children[1]
        val element = requireNotNull(box.getComponent<UIElementComponent>()) { "no element" }
        assertEquals(300f, element.width)
        assertEquals(200f, element.height)
        val layout = element.layout
        assertEquals(UiLayoutKind.VERTICAL, layout.kind)
        val padding = listOf(layout.paddingLeft, layout.paddingTop, layout.paddingRight, layout.paddingBottom)
        assertEquals(listOf(10f, 20f, 10f, 20f), padding)
        assertEquals(8f, layout.spacing)
        assertEquals(listOf("Row"), box.children.map { it.name })
    }
}
