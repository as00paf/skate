package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A menu opens with its initial-focus button focused, so `ui.confirm` alone activates it. */
class UiInitialFocusTest {

    private val screen = UiScreenSize(1000, 1000)
    private val layout = UiLayoutSystem(screen = { screen })
    private val events = EventSystem()
    private val input = UiInputSystem { UiInputFrame() }.also { it.events = events }
    private val clicks = mutableListOf<GameObject>()

    init {
        events.subscribe(UiButtonClicked::class) { clicks += it.button }
    }

    private val canvas = GameObject("Canvas").apply {
        addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
    }

    private fun GameObject.panel(name: String, visible: Boolean = true): GameObject {
        val go = GameObject(name).apply { addComponent(UIElementComponent(visible = visible).stretched()) }
        addChild(go)
        return go
    }

    private fun GameObject.button(name: String, y: Float, initialFocus: Boolean = false): GameObject {
        val go = GameObject(name).apply {
            val element = UIElementComponent().placed(0f, 0f, 100f, y, 200f, 80f)
            element.initialFocus = initialFocus
            addComponent(element)
            addComponent(UIButtonComponent())
        }
        addChild(go)
        return go
    }

    private fun frame(f: UiInputFrame = UiInputFrame()) {
        layout.layoutCanvas(canvas, screen)
        input.process(listOf(canvas), f)
    }

    private fun GameObject.element() = getComponent<UIElementComponent>()!!

    @Test
    fun InitialFocusButton_IsFocusedOnFirstFrame_ConfirmAloneClicksIt() {
        canvas.button("Play", 100f)
        val options = canvas.button("Options", 200f, initialFocus = true)

        frame()
        assertEquals(options.uId, input.focusedId)
        assertTrue(options.element().focused, "the focus outline shows")
        frame(UiInputFrame(confirm = true))
        assertEquals(listOf(options), clicks)
    }

    @Test
    fun WithoutInitialFocus_ANonModalMenuHasNoFocus() {
        canvas.button("Play", 100f)
        frame()
        frame(UiInputFrame(confirm = true))
        assertEquals(null, input.focusedId)
        assertEquals(emptyList<GameObject>(), clicks)
    }

    @Test
    fun ShowingAPanel_FocusesItsInitialFocusButton() {
        val hud = canvas.button("HudButton", 100f, initialFocus = true)
        val menu = canvas.panel("Menu", visible = false)
        val resume = menu.button("Resume", 300f, initialFocus = true)
        frame()
        assertEquals(hud.uId, input.focusedId)

        menu.element().visible = true
        frame()
        assertEquals(resume.uId, input.focusedId)
        frame(UiInputFrame(confirm = true))
        assertEquals(listOf(resume), clicks)
    }

    @Test
    fun InitialFocus_DoesNotStealFocusBackWhileShown() {
        val play = canvas.button("Play", 100f, initialFocus = true)
        val quit = canvas.button("Quit", 300f)
        frame()
        frame(UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        assertEquals(quit.uId, input.focusedId)
        frame()
        assertEquals(quit.uId, input.focusedId, "${play.name} keeps its focus only when it shows again")
    }

    @Test
    fun HidingAndShowingAgain_RefocusesTheInitialButton() {
        val menu = canvas.panel("Menu")
        val play = menu.button("Play", 100f, initialFocus = true)
        menu.button("Quit", 300f)
        frame()
        frame(UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        menu.element().visible = false
        frame()
        assertEquals(null, input.focusedId)
        menu.element().visible = true
        frame()
        assertEquals(play.uId, input.focusedId)
    }

    @Test
    fun RequestFocus_WaitsUntilShown_AndShowsTheOutlineAfterMouseUse() {
        val menu = canvas.panel("Menu", visible = false)
        canvas.button("Other", 600f)
        val resume = menu.button("Resume", 100f)
        frame(UiInputFrame(pointerX = 900f, pointerY = 900f))
        frame(UiInputFrame(pointerX = 800f, pointerY = 800f)) // the mouse moved: the pointer drives the UI

        resume.element().requestFocus()
        frame(UiInputFrame(pointerX = 800f, pointerY = 800f))
        assertEquals(null, input.focusedId, "a hidden widget cannot take the focus")
        assertTrue(resume.element().focusRequested, "the request waits for the widget to show")

        menu.element().visible = true
        frame(UiInputFrame(pointerX = 800f, pointerY = 800f))
        assertEquals(resume.uId, input.focusedId)
        assertTrue(resume.element().focused)
        assertFalse(resume.element().focusRequested)
    }

    @Test
    fun Reset_MakesInitialFocusApplyAgainOnTheNextPlay() {
        val play = canvas.button("Play", 100f, initialFocus = true)
        canvas.button("Quit", 300f)
        frame()
        frame(UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        input.reset(listOf(canvas))
        frame()
        assertEquals(play.uId, input.focusedId)
    }
}
