package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** One button at most is lit while mouse, keyboard, gamepad and touch take turns. */
class UiPointerSelectsTest {
    private val screen = UiScreenSize(1920, 1080)
    private val layout = UiLayoutSystem(screen = { screen })
    private val events = EventSystem()
    private val hovers = mutableListOf<Pair<String?, String?>>()
    private val input = UiInputSystem { UiInputFrame() }.also { it.events = events }

    init {
        events.subscribe(UiHoverChanged::class) { hovers += it.previous?.name to it.hovered?.name }
    }

    private fun menu(vararg names: String, modal: Boolean = false, order: Int = 0): GameObject {
        val canvas = GameObject("Canvas")
        canvas.addComponent(UICanvasComponent(sortOrder = order, scaleMode = UiScaleMode.CONSTANT_PIXEL, modal = modal))
        names.forEachIndexed { i, name ->
            val button = GameObject(name)
            button.addComponent(UIElementComponent().placed(0f, 0f, 100f, 100f + i * 100f, 200f, 80f))
            button.addComponent(UIButtonComponent())
            canvas.addChild(button)
        }
        layout.layoutCanvas(canvas, screen)
        return canvas
    }

    private fun lit(vararg canvases: GameObject): List<String> = canvases.flatMap { canvas ->
        UiTree.elements(canvas).filter { node ->
            val button = node.go.getComponent<UIButtonComponent>()
            node.element.focused || button?.hovered == true
        }.map { it.go.name }
    }

    private fun at(x: Float, y: Float) = UiInputFrame(x, y)

    @Test
    fun RestingPointer_NeitherLightsNorTakesTheFocusBack() {
        val menu = menu("A", "B", "C")
        val all = listOf(menu)
        input.process(all, at(0f, 0f))
        input.process(all, at(150f, 120f))
        assertEquals(listOf("A"), lit(menu))

        input.process(all, UiInputFrame(150f, 120f, navigate = setOf(UiDirection.DOWN)).withText(gamepad = true))
        assertEquals(listOf("B"), lit(menu))
        input.process(all, at(150f, 120f))
        assertEquals(listOf("B"), lit(menu), "the pointer still lies on A")

        input.process(all, UiInputFrame(151f, 320f, navigate = setOf(UiDirection.UP)))
        assertEquals(listOf("A"), lit(menu), "a key pressed while the mouse moves wins that frame")
        input.process(all, at(152f, 320f))
        assertEquals(listOf("C"), lit(menu))
        assertEquals(listOf<Pair<String?, String?>>(null to "A", "A" to "C"), hovers, "hover follows the pointer only")
    }

    @Test
    fun MenuShownUnderADrivingMouse_SelectsTheButtonThere_AndTheOneBehindGoesOut() {
        val hud = menu("Hud")
        input.process(listOf(hud), at(0f, 0f))
        input.process(listOf(hud), at(150f, 120f))
        assertEquals(listOf("Hud"), lit(hud))

        val dialog = menu("Yes", "No", modal = true, order = 5)
        input.process(listOf(hud, dialog), at(150f, 120f))
        assertEquals(listOf("Yes"), lit(hud, dialog))
        input.process(listOf(hud, dialog), UiInputFrame(150f, 120f, navigate = setOf(UiDirection.DOWN)))
        assertEquals(listOf("No"), lit(hud, dialog))
    }

    @Test
    fun PointerSelectsOff_MovesTheFocusOnlyByAClick() {
        val menu = menu("A", "B")
        menu.requireComponent<UICanvasComponent>().pointerSelects = false
        val all = listOf(menu)
        input.process(all, UiInputFrame(next = true))
        val a = input.focusedId
        input.process(all, at(150f, 220f))
        assertEquals(a, input.focusedId)
        assertEquals(listOf("B"), lit(menu))
        input.process(all, UiInputFrame(150f, 220f, pointerDown = true, pointerPressed = true))
        assertEquals("B", menu.children.first { it.uId == input.focusedId }.name)
    }

    @Test
    fun Touch_LightsOnlyWhileDown_AndAMenuItOpensLightsNothing() {
        val menu = menu("A", "B")
        val all = listOf(menu)
        var clicks = 0
        menu.children.first().requireComponent<UIButtonComponent>().onClick = {
            clicks++
            menu.children.last().requireComponent<UIElementComponent>().requestFocus()
        }
        fun touch(down: Boolean, pressed: Boolean = false, released: Boolean = false) =
            UiInputFrame(150f, 120f, down, pressed, released).withTouch(true)

        input.process(all, touch(down = true, pressed = true))
        assertEquals(listOf("A"), lit(menu))
        input.process(all, touch(down = false, released = true))
        assertEquals(1, clicks)
        assertEquals(emptyList<String>(), lit(menu))
        input.process(all, touch(down = false))
        assertEquals(emptyList<String>(), lit(menu))
        assertFalse(input.consumedInput, "nothing touches the button any more")
        assertEquals(listOf<Pair<String?, String?>>(null to "A", "A" to null), hovers)

        input.process(all, UiInputFrame(150f, 120f, next = true).withTouch(true))
        assertEquals(1, lit(menu).size, "a gamepad on the phone shows the focus again")
    }

    @Test
    fun PauseMenu_WithItsEngineRows_LightsOneRow_WhateverMixDrivesIt() {
        val options = GameOptions()
        options.register(FrameRateOption.option(FrameLimiter(), projectFps = 0))
        options.register(FullscreenOption.option(true, { false }, {}))
        val pause = PauseMenuSystem(setFrozen = {}, options = options).also { it.init(playingLevel()) }
        pause.open()
        val menu = pause.menu.orFail()
        layout.layoutCanvas(menu, screen)
        val all = listOf(menu)
        val scale = menu.requireComponent<UICanvasComponent>().scale
        val rows = listOf(FrameRateOption.OPTION_ID, FullscreenOption.OPTION_ID).map { PauseMenu.OPTION_PREFIX + it }
        for (name in rows) {
            val rect = PauseMenu.find(menu, name).orFail().requireComponent<UIElementComponent>().rect
            val x = (rect.x + rect.w / 2f) * scale
            val y = (rect.y + rect.h / 2f) * scale
            input.process(all, at(0f, 0f))
            input.process(all, at(x, y))
            assertEquals(listOf(name), lit(menu))
            input.process(all, UiInputFrame(x, y, navigate = setOf(UiDirection.UP)))
            input.process(all, at(x, y))
            assertEquals(1, lit(menu).size)
            assertTrue(name !in lit(menu))
        }
    }
}
