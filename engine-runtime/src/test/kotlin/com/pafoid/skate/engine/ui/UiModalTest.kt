package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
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

    @Test
    fun ACanvasHiddenByMenus_IsNotDrawn_OnlyWhileAMenuAboveItShows() {
        val screen = UiScreenSize(1280, 720)
        fun canvas(order: Int, set: UICanvasComponent.() -> Unit) = GameObject("Canvas$order").apply {
            addComponent(UICanvasComponent(sortOrder = order, scaleMode = UiScaleMode.CONSTANT_PIXEL).also(set))
            addChild(GameObject("Box").apply {
                addComponent(UIElementComponent().placed(0f, 0f, 10f * order, 0f, 5f, 5f))
                addComponent(UIImageComponent())
            })
        }
        val help = canvas(5) { hiddenByModal = true }
        val hud = canvas(6) {}
        val menu = canvas(10) { modal = true; visible = false }
        val toast = canvas(20) { hiddenByModal = true }
        val all = listOf(help, hud, menu, toast)
        val system = UiRenderSystem({ null }, mockk(), { null }, { null })
        fun quads(): Int {
            all.forEach { UiLayoutSystem(screen = { screen }).layoutCanvas(it, screen) }
            return UiDrawList().also { system.draw(it, all) }.quadCount
        }
        assertEquals(3, quads(), "menu closed: help, hud, toast")
        menu.requireComponent<UICanvasComponent>().visible = true
        assertEquals(3, quads(), "menu open: hud, menu, toast")
        hud.requireComponent<UICanvasComponent>().visible = false
        assertEquals(2, quads(), "the help stays hidden")
    }
}
