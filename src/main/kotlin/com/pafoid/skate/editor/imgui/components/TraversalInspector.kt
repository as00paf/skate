package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import imgui.ImGui

private const val TRAVERSAL = "component.TraversalComponent"

internal val TRAVERSAL_RUNTIME = setOf("state", "time", "plan", "lastRefusal", "lastReading", "sensor", "hold", "path", "lastLedgeRefusal",
    "climbHold", "move", "pose", "lastClimbRefusal", "clipSource", "clipCache", "poseName", "active")

fun TraversalComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    reflectedImgui(engine, skip = TRAVERSAL_RUNTIME)

    sectionHeader(strings.getString("$TRAVERSAL.runtime"))
    Tooltips.showIfPresent(strings, "$TRAVERSAL.runtime${Tooltips.SUFFIX}")
    readOnly(engine, "state", poseName)
    readOnly(engine, "ahead", lastReading.move.name + (lastReading.refusal?.let { " ($it)" } ?: ""))
    readOnly(engine, "lastRefusal", lastRefusal?.name ?: "-")
    readOnly(engine, "lastLedgeRefusal", lastLedgeRefusal?.name ?: "-")
    readOnly(engine, "lastClimbRefusal", lastClimbRefusal?.name ?: "-")
}

private fun TraversalComponent.readOnly(engine: Engine, field: String, value: String) {
    inspectorRow(engine.stringManager, "traversal.$field", "$TRAVERSAL.$field") { ImGui.textDisabled(value) }
}
