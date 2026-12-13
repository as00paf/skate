package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.RawInput
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The pause menu has its own action (Esc, gamepad Start); gamepad B only backs out of menus. */
class PauseActionTest {
    private class FakeRaw : RawInput {
        val keys = mutableSetOf<Int>()
        val pads = mutableSetOf<Int>()
        override fun isKeyDown(key: Int) = key in keys
        override fun wasKeyPressed(key: Int) = key in keys
        override fun isMouseButtonDown(button: Int) = false
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 0f
        override fun mouseDeltaY() = 0f
        override fun scrollY() = 0f
        override fun isGamepadConnected(pad: Int) = true
        override fun gamepadAxis(axis: Int, pad: Int) = 0f
        override fun isGamepadButtonDown(button: Int, pad: Int) = button in pads
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = button in pads
    }

    private val raw = FakeRaw()
    private val reader = ActionInputReader(raw).also { UiActions.bindDefaults(it.actions) }
    private val manager = SystemManager()
    private val pause = PauseMenuSystem(setFrozen = { manager.paused = it })
    private val input = UiInputSystem(ReaderUiInputSource(reader)).also { it.onPause = pause::open }
    private val scene = Scene("Level")

    init {
        listOf(pause, UiLayoutSystem(screen = { UiScreenSize(1920, 1080) }), input).forEach { manager.addSystem(it) }
        manager.start()
        manager.loadScene(scene)
        scene.isRunning = true
        frame()
    }

    private fun frame() {
        reader.update()
        manager.update(1f / 60f)
    }

    private fun tap(button: Int) {
        raw.pads += button
        frame()
        raw.pads -= button
        frame()
    }

    private fun tapKey(key: Int) {
        raw.keys += key
        frame()
        raw.keys -= key
        frame()
    }

    @Test
    fun BindDefaults_PauseIsEscAndStart_CancelKeepsEscAndB() {
        val map = ActionMap().also(UiActions::bindDefaults)

        assertEquals(
            listOf(ActionBinding.Key(Keys.ESCAPE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_START)),
            map.bindings(UiActions.PAUSE),
        )
        assertTrue(ActionBinding.GamepadButton(GamepadConstants.BUTTON_B) !in map.bindings(UiActions.PAUSE))
        assertTrue(ActionBinding.Key(Keys.ESCAPE) in map.bindings(UiActions.CANCEL))
        assertTrue(ActionBinding.GamepadButton(GamepadConstants.BUTTON_B) in map.bindings(UiActions.CANCEL))
    }

    @Test
    fun BindDefaults_KeepsAGamesOwnPauseDefinition() {
        val map = ActionMap().also(UiActions::bindDefaults)
        val custom = map.definition(UiActions.PAUSE)!!.copy(defaults = listOf(ActionBinding.Key(Keys.Q)))
        map.define(custom)

        UiActions.bindDefaults(map)

        assertEquals(listOf(ActionBinding.Key(Keys.Q)), map.bindings(UiActions.PAUSE))
    }

    @Test
    fun Start_OpensAndClosesThePauseMenu() {
        tap(GamepadConstants.BUTTON_START)
        assertTrue(pause.isOpen, "Start opens the pause menu")
        assertTrue(manager.paused)

        tap(GamepadConstants.BUTTON_START)
        assertFalse(pause.isOpen, "Start again resumes")
        assertFalse(manager.paused)
    }

    @Test
    fun Escape_OpensAndClosesThePauseMenu() {
        tapKey(Keys.ESCAPE)
        assertTrue(pause.isOpen)

        tapKey(Keys.ESCAPE)
        assertFalse(pause.isOpen)
    }

    @Test
    fun B_DuringPlay_DoesNotPause() {
        repeat(3) { tap(GamepadConstants.BUTTON_B) }

        assertFalse(pause.isOpen)
        assertFalse(manager.paused)
    }

    @Test
    fun B_BacksOutOfThePauseMenu() {
        tap(GamepadConstants.BUTTON_START)

        tap(GamepadConstants.BUTTON_B)

        assertFalse(pause.isOpen, "B closes the pause menu")
        assertFalse(manager.paused)
    }

    @Test
    fun BAndEscape_CloseAGameDialog_WithoutOpeningThePauseMenu() {
        val dialog = UICanvasComponent(sortOrder = 10, modal = true)
        dialog.onCancel = { dialog.visible = false }
        scene.addChild(GameObject("Dialog").addComponent(dialog))
        frame()

        tap(GamepadConstants.BUTTON_B)
        assertFalse(dialog.visible, "B backs out of the dialog")
        assertFalse(pause.isOpen)

        dialog.visible = true
        tapKey(Keys.ESCAPE)
        assertFalse(dialog.visible, "Esc backs out of the dialog")
        assertFalse(pause.isOpen, "and does not also pause")
    }
}
