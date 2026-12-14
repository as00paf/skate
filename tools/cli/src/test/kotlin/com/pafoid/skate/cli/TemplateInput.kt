package com.pafoid.skate.cli

import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectActions
import com.pafoid.skate.engine.input.RawInput
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.runtime.ReaderScriptInput

/**
 * A template's scripts read [actions] through the engine's action reader and device tracking, as in Play, from the
 * keys and gamepad buttons (`GamepadConstants`) the test holds. A held key presses its action once: hold it, run a
 * frame, release it, run another to press again.
 */
class TemplateInput(actions: ProjectActionSet) {
    val keys = mutableSetOf<Int>()
    val buttons = mutableSetOf<Int>()

    private val raw = object : RawInput {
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
        override fun isGamepadButtonDown(button: Int, pad: Int) = button in buttons
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = button in buttons
    }

    private val map = ActionMap().also { ProjectActions(it, readText = { null }).apply(actions) }
    private val reader = ActionInputReader(raw, map, schemes = InputSchemeTracker())

    val script: ScriptInput = ReaderScriptInput(reader)

    /** Once a frame: after the test set what is held, before the scripts run. */
    fun update() = reader.update()
}
