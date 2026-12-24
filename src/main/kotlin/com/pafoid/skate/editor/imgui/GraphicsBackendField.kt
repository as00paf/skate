package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.components.wrappedWarning
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import imgui.ImGui

object GraphicsBackendField {
    const val LABEL_KEY = "lbl.graphics_backend"
    const val TOOLTIP_KEY = "lbl.graphics_backend.tooltip"
    const val WARNING_KEY = "lbl.graphics_backend.experimental_warning"

    fun render(strings: StringManager, current: GraphicsBackend, comboWidth: (() -> Float)? = null): GraphicsBackend? {
        var picked: GraphicsBackend? = null
        MImGui.propertyRow(strings.getString(LABEL_KEY), strings.getString(TOOLTIP_KEY)) {
            comboWidth?.let { ImGui.setNextItemWidth(it()) }
            if (ImGui.beginCombo("##graphics_backend", strings.getString(current.labelKey))) {
                for (backend in GraphicsBackend.entries) {
                    if (ImGui.selectable(strings.getString(backend.labelKey), backend == current) && backend != current) picked = backend
                    Tooltips.show(strings, TOOLTIP_KEY)
                }
                ImGui.endCombo()
            }
            Tooltips.show(strings, TOOLTIP_KEY)
        }
        if ((picked ?: current).experimental) wrappedWarning(strings.getString(WARNING_KEY))
        return picked
    }

    fun renderRow(strings: StringManager, current: GraphicsBackend, onPick: (GraphicsBackend) -> Unit) {
        MImGui.helpedRow(strings.getString(LABEL_KEY), strings.getString(TOOLTIP_KEY)) {
            if (ImGui.beginCombo("##graphics_backend", strings.getString(current.labelKey))) {
                for (backend in GraphicsBackend.entries) {
                    val selected = backend == current
                    if (ImGui.selectable(strings.getString(backend.labelKey), selected) && !selected) onPick(backend)
                }
                ImGui.endCombo()
            }
        }
        if (current.experimental) wrappedWarning(strings.getString(WARNING_KEY))
    }
}
