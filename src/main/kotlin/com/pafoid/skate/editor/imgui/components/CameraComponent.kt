package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.CameraComponent


fun CameraComponent.imgui(engine: Engine) {
    fov = MImGui.dragFloat(engine.stringManager.getString("component.CameraComponent.fov"), fov)
    nearPlane = MImGui.dragFloat(engine.stringManager.getString("component.CameraComponent.nearPlane"), nearPlane)
    farPlane = MImGui.dragFloat(engine.stringManager.getString("component.CameraComponent.farPlane"), farPlane)
    zoom = MImGui.dragFloat(engine.stringManager.getString("component.CameraComponent.zoom"), zoom)

    val isOrthographicLabel = engine.stringManager.getString("component.CameraComponent.isOrthographic")
    if (MImGui.checkbox(isOrthographicLabel, isOrthographic, "isOrthographic")) {
        isOrthographic = !isOrthographic
    }

    val isDefaultLabel = engine.stringManager.getString("component.CameraComponent.isDefault")
    if (MImGui.checkbox(isDefaultLabel, isDefault, "isDefault")) {
        isDefault = !isDefault
    }

    reflectedImgui(engine, skip = DRAWN_ABOVE)

}

private val DRAWN_ABOVE = setOf("fov", "nearPlane", "farPlane", "zoom", "isOrthographic", "isDefault")
