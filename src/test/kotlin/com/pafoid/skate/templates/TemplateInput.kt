package com.pafoid.skate.templates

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
 * keys, gamepad buttons (`GamepadConstants`) and axes the test holds.
 */
class TemplateInput(actions: ProjectActionSet) {
    val keys = mutableSetOf<Int>()
    val buttons = mutableSetOf<Int>()
    val axes = FloatArray(6)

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
        override fun gamepadAxis(axis: Int, pad: Int) = axes[axis]
        override fun isGamepadButtonDown(button: Int, pad: Int) = button in buttons
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = button in buttons
    }

    private val map = ActionMap()
    private val reader = ActionInputReader(raw, map, schemes = InputSchemeTracker())

    /** Problems the engine found in [actions] when applying them; none for a sound template. */
    val issues = ProjectActions(map, readText = { null }).apply { apply(actions) }.issues

    val script: ScriptInput = ReaderScriptInput(reader)

    /** Once a frame: after the test set what is held, before the scripts run. */
    fun update() = reader.update()

    fun releaseAll() {
        keys.clear()
        buttons.clear()
        axes.fill(0f)
    }
}
