package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import imgui.ImGui

internal const val SUN_DRIVEN_KEY = "inspector.sun.driven_by_cycle"
internal const val SHADOW_ADVANCED_KEY = "inspector.sun.shadow_advanced"
internal const val DISABLE_CYCLE_KEY = "inspector.sun.disable_cycle"

fun DirectionalLightComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val cycle = drivingDayNightCycle()
    if (cycle != null) {
        wrappedHint(strings.getString(SUN_DRIVEN_KEY))
        if (strings.tipped(ImGui.button(strings.label(DISABLE_CYCLE_KEY)), DISABLE_CYCLE_KEY)) {
            EditorViews.objects.setComponentEnabled(cycle, false)
        }
        ImGui.beginDisabled()
    }

    lightRows(strings, locked = cycle != null)
    if (cycle != null) ImGui.endDisabled()

    val key = "component.DirectionalLightComponent."
    if (MImGui.checkbox(strings.getString("${key}castShadows"), castShadows, "castShadows")) {
        castShadows = !castShadows
    }
    if (MImGui.checkbox(strings.getString("${key}autoCalculateBounds"), autoCalculateBounds, "autoCalculateBounds")) {
        autoCalculateBounds = !autoCalculateBounds
    }
    shadowDistance = MImGui.dragFloat(strings.getString("${key}shadowDistance"), shadowDistance)

    if (autoCalculateBounds) ImGui.beginDisabled()
    orthoLeft = MImGui.dragFloat(strings.getString("${key}orthoLeft"), orthoLeft)
    orthoRight = MImGui.dragFloat(strings.getString("${key}orthoRight"), orthoRight)
    orthoBottom = MImGui.dragFloat(strings.getString("${key}orthoBottom"), orthoBottom)
    orthoTop = MImGui.dragFloat(strings.getString("${key}orthoTop"), orthoTop)
    orthoNear = MImGui.dragFloat(strings.getString("${key}orthoNear"), orthoNear)
    orthoFar = MImGui.dragFloat(strings.getString("${key}orthoFar"), orthoFar)
    if (autoCalculateBounds) ImGui.endDisabled()

    if (ImGui.collapsingHeader(strings.label(SHADOW_ADVANCED_KEY))) {
        depthBias = MImGui.dragFloat(strings.getString("${key}depthBias"), depthBias)
        slopeScaledBias = MImGui.dragFloat(strings.getString("${key}slopeScaledBias"), slopeScaledBias)
        if (MImGui.checkbox(strings.getString("${key}stabilizeProjection"), stabilizeProjection, "stabilizeProjection")) {
            stabilizeProjection = !stabilizeProjection
        }
    }
}

private fun DirectionalLightComponent.lightRows(strings: StringManager, locked: Boolean) {
    val key = "component.DirectionalLightComponent."
    val shownColor = if (locked) currentColor else color
    val lightColor = floatArrayOf(shownColor.x, shownColor.y, shownColor.z)
    if (MImGui.colorEdit3(strings.getString("${key}color"), lightColor)) {
        color.set(lightColor[0], lightColor[1], lightColor[2])
    }

    val shownIntensity = if (locked) currentIntensity else intensity
    val newIntensity = MImGui.sliderFloat(shownIntensity, strings.getString("${key}intensity"))
    if (!locked) intensity = newIntensity

    MImGui.drawVec3Control(strings.getString("${key}direction"), if (locked) currentDirection else direction)
}
