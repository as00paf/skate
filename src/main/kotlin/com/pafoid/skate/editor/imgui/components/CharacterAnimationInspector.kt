package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import imgui.ImGui

private const val CHARACTER_ANIMATION = "component.CharacterAnimationComponent"

/**
 * CharacterAnimationComponent inspector (GPL-40f): the generic rows draw the blendTimes map; then what reached the animator
 * this frame, read-only: the state, the clip requested and the parameters the character wrote.
 */
fun CharacterAnimationComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    reflectedImgui(engine)

    sectionHeader(strings.getString("$CHARACTER_ANIMATION.runtime"))
    Tooltips.showIfPresent(strings, "$CHARACTER_ANIMATION.runtime${Tooltips.SUFFIX}")
    readOnly(engine, "state", state.ifBlank { "-" })
    readOnly(engine, "clip", clip ?: "-")
    readOnly(engine, "parameters", runtimeParameters())
}

/** The parameters written this frame as `name = value` lines, floats, bools then triggers ("-" when none). */
internal fun CharacterAnimationComponent.runtimeParameters(): String = (
    parameters.floatValues.map { (name, value) -> "$name = %.2f".format(value) } +
        parameters.boolValues.map { (name, value) -> "$name = $value" } +
        parameters.setTriggers.map { "$it (trigger)" }
    ).joinToString("\n").ifEmpty { "-" }

private fun CharacterAnimationComponent.readOnly(engine: Engine, field: String, value: String) {
    inspectorRow(engine.stringManager, "characterAnimation.$field", "$CHARACTER_ANIMATION.$field") { ImGui.textDisabled(value) }
}
