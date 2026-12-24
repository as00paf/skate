package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A text input draws its placeholder (translated) or the typed text (as is), and its open on-screen keyboard. */
class UiTextInputRenderTest {

    private val strings = mockk<StringManager>().also {
        every { it.getString(any()) } answers { "<${firstArg<String>()}>" }
    }
    private val drawn = mutableListOf<String>()
    private val font = object : UiFont {
        override fun measure(text: String, size: Float) = text.length * size * 0.5f
        override fun draw(
            list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float,
        ): Float {
            drawn += text
            return 0f
        }
    }
    private val system = UiRenderSystem({ null }, strings, { font }, { null })
    private val canvas = GameObject("Canvas").apply {
        addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
    }
    private val go = GameObject("NameInput").apply {
        addComponent(UIElementComponent().placed(0f, 0f, 100f, 100f, 400f, 64f))
        addComponent(UITextInputComponent(placeholderKey = UiFactory.DEFAULT_TEXT_INPUT_KEY))
    }.also { canvas.addChild(it) }
    private val field get() = go.requireComponent<UITextInputComponent>()

    private fun draw(): UiDrawList {
        drawn.clear()
        UiLayoutSystem(screen = { UiScreenSize(1280, 720) }).layoutCanvas(canvas, UiScreenSize(1280, 720))
        return UiDrawList().also { system.draw(it, listOf(canvas)) }
    }

    @Test
    fun EmptyField_ShowsThePlaceholder_TypedTextShowsAsIs() {
        draw()
        assertEquals(listOf("<ui.default.text_input>"), drawn)
        field.text = "ui.default.text"
        draw()
        assertEquals(listOf("ui.default.text"), drawn, "the player's text is never looked up as a key")
    }

    @Test
    fun OpenKeyboard_DrawsEveryKey_WithTranslatedLabelsForTheWideKeys() {
        field.keyboard = UiKeyboardState(lowerCase = true)
        draw()
        val keys = UiOnScreenKeyboard.rows.flatten()
        assertEquals(keys.size + 1, drawn.size, "the placeholder, then one label per key")
        assertTrue("a" in drawn && "z" in drawn && "7" in drawn)
        val wide = listOf("<ui.keyboard.space>", "<ui.keyboard.delete>", "<ui.keyboard.case>", "<ui.keyboard.done>")
        assertTrue(wide.all { it in drawn })
    }
}
