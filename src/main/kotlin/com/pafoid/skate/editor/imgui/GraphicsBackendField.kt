package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import imgui.ImGui

object GraphicsBackendField {
    const val LABEL_KEY = "lbl.graphics_backend"
    const val TOOLTIP_KEY = "lbl.graphics_backend.tooltip"
    const val WARNING_KEY = "lbl.graphics_backend.experimental_warning"

    fun render(strings: StringManager, current: GraphicsBackend, width: Float = 260f): GraphicsBackend? {
        var picked: GraphicsBackend? = null
        ImGui.setNextItemWidth(width)
        if (ImGui.beginCombo(strings.label(LABEL_KEY), strings.getString(current.labelKey))) {
            for (backend in GraphicsBackend.entries) {
                if (ImGui.selectable(strings.getString(backend.labelKey), backend == current) && backend != current) picked = backend
                Tooltips.show(strings, TOOLTIP_KEY)
            }
            ImGui.endCombo()
        }
        Tooltips.show(strings, TOOLTIP_KEY)
        if ((picked ?: current).experimental) MImGui.warningText(strings.getString(WARNING_KEY))
        return picked
    }
}
