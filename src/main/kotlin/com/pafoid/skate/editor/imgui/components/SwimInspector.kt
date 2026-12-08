package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.SwimComponent
import imgui.ImGui

private const val SWIM = "component.SwimComponent"

/** Runtime fields of [SwimComponent], shown read-only instead of as editable rows. */
internal val SWIM_RUNTIME = setOf("state", "time", "velocity", "pitch", "savedGravityScale", "active", "breath", "publishedBreath", "breathFraction",
    "hopLeft", "diveYaw", "diveClip", "climbOutMinHeight", "climbOutMaxHeight")

/**
 * SwimComponent inspector (GPL-67): the generic rows (depths, speeds, the dive, the flow, the breath and the animations
 * map), then the live state read-only: what the swimmer does, its body pitch and its breath left.
 */
fun SwimComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    reflectedImgui(engine, skip = SWIM_RUNTIME)

    sectionHeader(strings.getString("$SWIM.runtime"))
    Tooltips.showIfPresent(strings, "$SWIM.runtime${Tooltips.SUFFIX}")
    readOnly(engine, "state", state.name)
    readOnly(engine, "pitch", "%.0f°".format(pitch))
    readOnly(engine, "breath", if (breathSeconds <= 0f) "∞" else "%.0f %%".format(breathFraction * 100f))
}

private fun readOnly(engine: Engine, field: String, value: String) {
    inspectorRow(engine.stringManager, "swim.$field", "$SWIM.$field") { ImGui.textDisabled(value) }
}
