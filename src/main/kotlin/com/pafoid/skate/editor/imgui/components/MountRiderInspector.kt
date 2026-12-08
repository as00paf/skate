package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import imgui.ImGui

private const val MOUNT_RIDER = "component.MountRiderComponent"

/** MountRiderComponent inspector (GPL-40d): the generic tuning rows, then the live mount state read-only. */
fun MountRiderComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    reflectedImgui(engine)

    sectionHeader(strings.getString("$MOUNT_RIDER.runtime"))
    Tooltips.showIfPresent(strings, "$MOUNT_RIDER.runtime${Tooltips.SUFFIX}")
    readOnly(engine, "mounted", strings.getString(if (mounted) "$MOUNT_RIDER.mounted.yes" else "$MOUNT_RIDER.mounted.no"))
    readOnly(engine, "carried", strings.getString(if (carried) "$MOUNT_RIDER.mounted.yes" else "$MOUNT_RIDER.mounted.no"))
    readOnly(engine, "mountDistance", if (mountDistance.isNaN()) "-" else "%.2f m".format(mountDistance))
}

private fun MountRiderComponent.readOnly(engine: Engine, field: String, value: String) {
    inspectorRow(engine.stringManager, "mountRider.$field", "$MOUNT_RIDER.$field") { ImGui.textDisabled(value) }
}
