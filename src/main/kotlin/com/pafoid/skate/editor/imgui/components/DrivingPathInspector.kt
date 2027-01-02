package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.PathOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent

private const val PATH = "component.DrivingPathComponent"

fun DrivingPathComponent.imgui(engine: Engine) {
    reflectedImgui(engine)
    gameObject?.let { addPointButton(engine, it, "$PATH.addPoint.tooltip") }
}

internal fun drivingPathPoint(engine: Engine, point: GameObject) {
    val path = point.parent?.takeIf { PathOps.pathWith(point) === it } ?: return
    val strings = engine.stringManager
    wrappedHint(strings.getString("$PATH.point", path.children.indexOf(point) + 1, path.children.size, path.name))
    addPointButton(engine, point, "$PATH.addPoint.after.tooltip")
}

private fun addPointButton(engine: Engine, target: GameObject, tooltipKey: String) {
    val strings = engine.stringManager
    val clicked = strings.tippedWith(MImGui.fitButton(strings.label("$PATH.addPoint", "${Icons.PLUS} ")), tooltipKey)
    val scene = engine.sceneManager.currentScene
    if (clicked && scene != null) {
        EditorViews.run(PathOps.addPoint, PathOps.AddPoint(EntityOps.Targets.of(scene, listOf(target))))
    }
}
