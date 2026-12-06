package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.getComponent

/**
 * The enabled [DayNightCycleComponent] that rewrites this light's colour, intensity and direction every frame
 * (`DayNightCycleSystem`), or null when nothing drives it (EDT-139). Only the scene's sun ([SceneSun.of]) is driven,
 * and only while its scene's cycle is enabled, so the inspector locks exactly the fields an edit would not stick on.
 */
internal fun DirectionalLightComponent.drivingDayNightCycle(): DayNightCycleComponent? {
    var root = gameObject ?: return null
    while (true) root = root.parent ?: break
    val scene = root as? Scene ?: return null
    val cycle = scene.getComponent<DayNightCycleComponent>()?.takeIf { it.enabled } ?: return null
    return cycle.takeIf { SceneSun.of(scene) === this }
}
