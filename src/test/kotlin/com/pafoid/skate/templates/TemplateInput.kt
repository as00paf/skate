package com.pafoid.skate.templates

import com.pafoid.skate.engine.input.FakeRawInput
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectActions
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.runtime.ReaderScriptInput

/**
 * A template's scripts read [actions] through the engine's action reader and device tracking, as in Play, from the
 * keys, gamepad buttons (`GamepadConstants`) and axes the test holds.
 */
class TemplateInput(actions: ProjectActionSet) {
    private val raw = FakeRawInput()
    val keys get() = raw.keys
    val buttons get() = raw.buttons
    val axes get() = raw.axes

    private val map = ActionMap()
    private val reader = ActionInputReader(raw, map, schemes = InputSchemeTracker())

    /** Problems the engine found in [actions] when applying them; none for a sound template. */
    val issues = ProjectActions(map, readText = { null }).apply { apply(actions) }.issues

    val script: ScriptInput = ReaderScriptInput(reader)

    /** Once a frame: after the test set what is held, before the scripts run. */
    fun update() = reader.update()

    fun releaseAll() = raw.releaseAll()
}
