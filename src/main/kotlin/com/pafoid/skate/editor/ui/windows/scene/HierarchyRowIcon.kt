package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.hasComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.ui.UICanvasComponent

object HierarchyRowIcon {
    fun of(obj: GameObject): String = when {
        obj.hasComponent<DirectionalLightComponent>() ||
            obj.hasComponent<PointLightComponent>() ||
            obj.hasComponent<SpotLightComponent>() -> Icons.SUN
        obj.hasComponent<CameraComponent>() -> Icons.CAMERA
        obj.hasComponent<UICanvasComponent>() -> Icons.WINDOW_MAXIMIZE
        obj.hasComponent<AudioComponent>() -> Icons.MUSIC
        obj.hasComponent<RenderComponent>() -> Icons.CUBE
        obj.hasComponent<WorldTextComponent>() -> Icons.FILE_FONT
        else -> Icons.CIRCLE
    }
}
