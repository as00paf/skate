package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import imgui.ImGui

internal const val SUN_DRIVEN_KEY = "inspector.sun.driven_by_cycle"
internal const val DISABLE_CYCLE_KEY = "inspector.sun.disable_cycle"

fun DirectionalLightComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    // EDT-139: the Day/Night cycle rewrites the sun's colour, intensity and direction every frame, so an edit there
    // would snap back. Show them greyed with a way out instead.
    val cycle = drivingDayNightCycle()
    if (cycle != null) {
        wrappedHint(strings.getString(SUN_DRIVEN_KEY))
        if (strings.tipped(ImGui.button(strings.label(DISABLE_CYCLE_KEY)), DISABLE_CYCLE_KEY)) {
            engine.eventSystem.publish(ViewportAction.SetComponentEnabled(cycle, false))
        }
        ImGui.beginDisabled()
    }

    val lightColor = floatArrayOf(color.x, color.y, color.z)
    if (MImGui.colorEdit3(strings.getString("component.DirectionalLightComponent.color"), lightColor)) {
        color.set(lightColor[0], lightColor[1], lightColor[2])
    }

    intensity =
        MImGui.sliderFloat(intensity, strings.getString("component.DirectionalLightComponent.intensity"))

    MImGui.drawVec3Control(strings.getString("component.DirectionalLightComponent.direction"), direction)

    if (cycle != null) ImGui.endDisabled()

    orthoLeft =
        MImGui.dragFloat(engine.stringManager.getString("component.DirectionalLightComponent.orthoLeft"), orthoLeft)
    orthoRight =
        MImGui.dragFloat(engine.stringManager.getString("component.DirectionalLightComponent.orthoRight"), orthoRight)
    orthoBottom =
        MImGui.dragFloat(engine.stringManager.getString("component.DirectionalLightComponent.orthoBottom"), orthoBottom)
    orthoTop =
        MImGui.dragFloat(engine.stringManager.getString("component.DirectionalLightComponent.orthoTop"), orthoTop)
    orthoNear =
        MImGui.dragFloat(engine.stringManager.getString("component.DirectionalLightComponent.orthoNear"), orthoNear)
    orthoFar =
        MImGui.dragFloat(engine.stringManager.getString("component.DirectionalLightComponent.orthoFar"), orthoFar)
    depthBias =
        MImGui.dragFloat(engine.stringManager.getString("component.DirectionalLightComponent.depthBias"), depthBias)
    slopeScaledBias = MImGui.dragFloat(
        engine.stringManager.getString("component.DirectionalLightComponent.slopeScaledBias"),
        slopeScaledBias
    )
    shadowDistance =
        MImGui.dragFloat(
            engine.stringManager.getString("component.DirectionalLightComponent.shadowDistance"),
            shadowDistance
        )

    if (MImGui.checkbox(engine.stringManager.getString("component.DirectionalLightComponent.castShadows"), castShadows, "castShadows")) {
        castShadows = !castShadows
    }
    if (MImGui.checkbox(engine.stringManager.getString("component.DirectionalLightComponent.stabilizeProjection"), stabilizeProjection, "stabilizeProjection")) {
        stabilizeProjection = !stabilizeProjection
    }
    if (MImGui.checkbox(engine.stringManager.getString("component.DirectionalLightComponent.autoCalculateBounds"), autoCalculateBounds, "autoCalculateBounds")) {
        autoCalculateBounds = !autoCalculateBounds
    }
}