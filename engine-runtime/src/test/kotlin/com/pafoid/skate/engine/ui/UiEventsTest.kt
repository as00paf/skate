package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** UiInputSystem publishes UiButtonClicked and UiFocusChanged on the EventSystem it is given. */
class UiEventsTest {

    private val screen = UiScreenSize(1000, 500)
    private val layout = UiLayoutSystem(screen = { screen })
    private val events = EventSystem()
    private val input = UiInputSystem { UiInputFrame() }.also { it.events = events }
    private val clicks = mutableListOf<UiButtonClicked>()
    private val focus = mutableListOf<UiFocusChanged>()

    init {
        events.subscribe(UiButtonClicked::class) { clicks += it }
        events.subscribe(UiFocusChanged::class) { focus += it }
    }

    private fun canvas(modal: Boolean = false) = GameObject("Canvas").apply {
        addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL, modal = modal))
    }

    private fun GameObject.button(name: String, y: Float, onClick: (() -> Unit)? = null): GameObject {
        val go = GameObject(name).apply {
            addComponent(UIElementComponent().placed(0f, 0f, 100f, y, 200f, 100f))
            addComponent(UIButtonComponent().also { it.onClick = onClick })
        }
        addChild(go)
        return go
    }

    private fun press(x: Float, y: Float) = UiInputFrame(x, y, pointerDown = true, pointerPressed = true)
    private fun release(x: Float, y: Float) = UiInputFrame(x, y, pointerReleased = true)
    private fun move(x: Float, y: Float) = UiInputFrame(x, y)

    @Test
    fun PointerReleaseOverButton_PublishesClickAfterOnClick() {
        val order = mutableListOf<String>()
        events.subscribe(UiButtonClicked::class) { order += "event" }
        val c = canvas()
        val b = c.button("b", 100f) { order += "onClick" }
        layout.layoutCanvas(c, screen)

        input.process(listOf(c), press(150f, 150f))
        assertEquals(0, clicks.size, "press alone is not a click")
        input.process(listOf(c), release(150f, 150f))

        assertEquals(listOf(UiButtonClicked(b)), clicks)
        assertEquals(listOf("onClick", "event"), order)
    }

    @Test
    fun PointerReleasedOffButton_PublishesNoClick() {
        val c = canvas()
        c.button("b", 100f)
        layout.layoutCanvas(c, screen)
        input.process(listOf(c), press(150f, 150f))
        input.process(listOf(c), release(900f, 450f))
        assertEquals(0, clicks.size)
    }

    @Test
    fun ButtonWithoutOnClick_StillPublishesClick() {
        val c = canvas()
        val b = c.button("scripted", 100f)
        layout.layoutCanvas(c, screen)
        input.process(listOf(c), UiInputFrame(next = true))
        input.process(listOf(c), UiInputFrame(confirm = true))
        assertEquals(listOf(UiButtonClicked(b)), clicks)
    }

    @Test
    fun Confirm_OnFocusedButton_PublishesClick() {
        val c = canvas()
        c.button("top", 50f)
        val bottom = c.button("bottom", 250f)
        layout.layoutCanvas(c, screen)
        input.process(listOf(c), UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        input.process(listOf(c), UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        input.process(listOf(c), UiInputFrame(confirm = true))
        assertEquals(listOf(UiButtonClicked(bottom)), clicks)
    }

    @Test
    fun Confirm_WithoutFocus_PublishesNothing() {
        val c = canvas()
        c.button("b", 100f)
        layout.layoutCanvas(c, screen)
        input.process(listOf(c), UiInputFrame(confirm = true))
        assertEquals(0, clicks.size)
    }

    @Test
    fun NavigationAndTab_PublishFocusChangesWithPreviousAndFocused() {
        val c = canvas()
        val top = c.button("top", 50f)
        val bottom = c.button("bottom", 250f)
        layout.layoutCanvas(c, screen)

        input.process(listOf(c), UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        input.process(listOf(c), UiInputFrame(navigate = setOf(UiDirection.DOWN)))
        input.process(listOf(c), UiInputFrame(previous = true))
        input.process(listOf(c), UiInputFrame())

        assertEquals(
            listOf(UiFocusChanged(null, top), UiFocusChanged(top, bottom), UiFocusChanged(bottom, top)),
            focus,
            "one event per move, none on a frame where focus stays",
        )
    }

    @Test
    fun PointerHoverAndPress_PublishFocusChanges() {
        val c = canvas()
        val top = c.button("top", 50f)
        val bottom = c.button("bottom", 250f)
        layout.layoutCanvas(c, screen)

        input.process(listOf(c), move(10f, 10f))
        input.process(listOf(c), move(150f, 100f))
        input.process(listOf(c), press(150f, 300f))

        assertEquals(listOf(UiFocusChanged(null, top), UiFocusChanged(top, bottom)), focus)
    }

    @Test
    fun FocusedButtonRemoved_PublishesLossWithTheRemovedObject() {
        val c = canvas()
        val b = c.button("b", 100f)
        layout.layoutCanvas(c, screen)
        input.process(listOf(c), UiInputFrame(next = true))
        b.requireComponent<UIElementComponent>().interactable = false
        input.process(listOf(c), UiInputFrame())

        assertEquals(2, focus.size)
        assertSame(b, focus[1].previous)
        assertEquals(null, focus[1].focused)
    }

    @Test
    fun ModalAutoFocus_PublishesOnce() {
        val menu = canvas(modal = true)
        val first = menu.button("first", 50f)
        layout.layoutCanvas(menu, screen)
        input.process(listOf(menu), UiInputFrame())
        input.process(listOf(menu), UiInputFrame())
        assertEquals(listOf(UiFocusChanged(null, first)), focus)
    }

    @Test
    fun Reset_ThenFocusAgain_StartsFromNull() {
        val c = canvas()
        val b = c.button("b", 100f)
        layout.layoutCanvas(c, screen)
        input.process(listOf(c), UiInputFrame(next = true))
        input.reset(listOf(c))
        input.process(listOf(c), UiInputFrame())
        assertEquals(listOf(UiFocusChanged(null, b)), focus, "reset happens with Play stopped and publishes nothing")
        input.process(listOf(c), UiInputFrame(next = true))
        assertEquals(listOf(UiFocusChanged(null, b), UiFocusChanged(null, b)), focus)
    }

    @Test
    fun WithoutEventSystem_ClicksStillWork() {
        var clicked = 0
        val plain = UiInputSystem { UiInputFrame() }
        val c = canvas()
        c.button("b", 100f) { clicked++ }
        layout.layoutCanvas(c, screen)
        plain.process(listOf(c), press(150f, 150f))
        plain.process(listOf(c), release(150f, 150f))
        assertEquals(1, clicked)
    }
}
