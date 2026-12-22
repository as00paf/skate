package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import imgui.ImGui

private const val SKATE_STATE = "component.SkateStateComponent"

/**
 * SkateStateComponent inspector: the generic rows draw the stance, the skeleton config, the tuning sections (input,
 * push, ride, air, grind, manual, bail, tricks, spotCamera, lookPreview, prediction) and the animations map; then the
 * live riding state, read-only, so a designer sees why the skater is in BAIL.
 */
fun SkateStateComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    reflectedImgui(engine)

    sectionHeader(strings.getString("$SKATE_STATE.runtime"))
    Tooltips.showIfPresent(strings, "$SKATE_STATE.runtime${Tooltips.SUFFIX}")
    readOnly(engine, "state", state.name)
    readOnly(engine, "stateTime", "%.2f s".format(stateTime))
    readOnly(engine, "speed", "%.2f m/s".format(speed))
    readOnly(engine, "groundSurface", groundSurface?.id ?: "-")
    readOnly(engine, "airborneTime", "%.2f s".format(airborneTime))
    readOnly(engine, "trick", trick?.name ?: "-")
    readOnly(engine, "fakie", strings.getString(if (fakie) "$SKATE_STATE.fakie.yes" else "$SKATE_STATE.fakie.no"))
    readOnly(engine, "manualAngle", "%.1f°".format(manualAngle))
}

private fun SkateStateComponent.readOnly(engine: Engine, field: String, value: String) {
    inspectorRow(engine.stringManager, "skateState.$field", "$SKATE_STATE.$field") { ImGui.textDisabled(value) }
}
