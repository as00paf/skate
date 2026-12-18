package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.TransformAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Transform
import imgui.ImGui

/** Groups inspector edits into undo entries; the inspector shows one Transform at a time. */
private val editTracker = TransformEditTracker()

fun Transform.imgui(engine: Engine) {
    editTracker.beforeDraw(this)
    drawControls()
    val go = gameObject ?: return
    val interacting = ImGui.isAnyItemActive() || ImGui.isMouseDown(0)
    editTracker.afterDraw(go, this, interacting).forEach { engine.eventSystem.publish(TransformAction.Edited(it, MultiEdit.mirrorTransform(it))) }
}

private fun Transform.drawControls() {
    MImGui.drawVec3TransformControl("translation", translation)
    MImGui.drawVec3TransformControl("rotation", rotation, 0f, MImGui.SENSIBILITY_ROTATION)
    MImGui.drawVec3TransformControl("scale", scale, 1f, MImGui.SENSIBILITY_SCALE, true)
}