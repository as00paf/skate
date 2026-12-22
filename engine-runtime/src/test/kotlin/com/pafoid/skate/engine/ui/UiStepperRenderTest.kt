package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UiStepperRenderTest {

    private val strings = mockk<StringManager>().also { every { it.getString(any()) } answers { firstArg() } }
    private val drawn = LinkedHashMap<String, ClosedFloatingPointRange<Float>>()
    private val font = object : UiFont {
        override fun measure(text: String, size: Float) = text.length * size * 0.5f
        override fun draw(
            list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float,
        ): Float {
            drawn[text] = x..x + measure(text, size)
            return 0f
        }
    }

    private fun draw(label: String, step: ((Int) -> Unit)?) {
        drawn.clear()
        val canvas = GameObject("Canvas").apply {
            addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
            addChild(
                GameObject("Row").apply {
                    addComponent(UIElementComponent().placed(0f, 0f, 0f, 0f, 400f, 50f))
                    addComponent(UIButtonComponent(labelKey = label, fontSize = 40f).also { it.onStep = step })
                },
            )
        }
        val size = UiScreenSize(1280, 720)
        UiLayoutSystem(screen = { size }).layoutCanvas(canvas, size)
        UiRenderSystem({ null }, strings, { font }, { null }).draw(UiDrawList(), listOf(canvas))
    }

    @Test
    fun stepper_DrawsAnArrowAtEachEnd_AndShrinksALongLabelBetweenThem() {
        val long = "a label that is far too long for its row"
        draw(long) {}

        assertEquals(setOf("<", ">", long), drawn.keys)
        val text = drawn.getValue(long)
        assertTrue(text.start >= drawn.getValue("<").endInclusive, "$drawn")
        assertTrue(text.endInclusive <= drawn.getValue(">").start, "$drawn")
    }

    @Test
    fun ordinaryButton_DrawsOnlyItsLabel() {
        draw("Resume", null)
        assertEquals(setOf("Resume"), drawn.keys)
    }
}
