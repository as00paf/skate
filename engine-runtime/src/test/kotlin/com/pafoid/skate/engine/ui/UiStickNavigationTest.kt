package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.FakeInputBackend
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

private const val DT = 1f / 60f

/** A gamepad over two buttons, one above the other, through the default bindings. */
class UiStickNavigationTest {
    private val backend = FakeInputBackend()
    private val provider = InputProvider(mockk<LoggerService>(relaxed = true), backend).also { it.attach() }
    private val pad = FakeInputBackend.Pad("Pad")
    private val input = InputSystem(provider, EventSystem()).also { UiActions.bindDefaults(it.actionMap) }
    private val ui = UiInputSystem(ReaderUiInputSource(input.reader))
    private val component = UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL)
    private val canvas = GameObject("Canvas").addComponent(component)
    private val top = button("Top", 100f)
    private val bottom = button("Bottom", 300f)
    private val systems = listOf(input, UiLayoutSystem(screen = { UiScreenSize(1000, 1000) }), ui)

    init {
        backend.plug(0, pad)
        val scene = Scene("Level").apply {
            addChild(canvas)
            isRunning = true
        }
        systems.forEach { it.init(scene) }
        frame()
    }

    private fun button(name: String, y: Float) = GameObject(name)
        .addComponent(UIElementComponent().placed(0f, 0f, 100f, y, 200f, 80f).also { it.initialFocus = name == "Top" })
        .addComponent(UIButtonComponent())
        .also { canvas.addChild(it) }

    private fun frame() {
        systems.forEach { it.update(DT) }
        provider.endFrame()
    }

    private fun stickDown(value: Float) {
        pad.axes[GamepadConstants.AXIS_LEFT_Y] = value
        frame()
    }

    private fun dpadDown() {
        pad.buttons[GamepadConstants.BUTTON_DPAD_DOWN] = true
        frame()
        pad.buttons[GamepadConstants.BUTTON_DPAD_DOWN] = false
        frame()
    }

    @Test
    fun NoModalCanvas_StickLeavesTheFocus_DpadMovesItWhileTheStickIsHeld() {
        assertEquals(top.uId, ui.focusedId)

        stickDown(1f)
        repeat(60) { frame() }
        assertEquals(top.uId, ui.focusedId)

        dpadDown()
        assertEquals(bottom.uId, ui.focusedId)
    }

    @Test
    fun ModalCanvas_StickAndDpadMoveTheFocus() {
        component.modal = true

        stickDown(1f)
        assertEquals(bottom.uId, ui.focusedId)
        stickDown(0f)

        stickDown(-1f)
        assertEquals(top.uId, ui.focusedId)
        stickDown(0f)

        dpadDown()
        assertEquals(bottom.uId, ui.focusedId)
    }
}
