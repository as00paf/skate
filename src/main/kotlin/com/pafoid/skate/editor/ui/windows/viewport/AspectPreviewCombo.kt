package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.settings.AspectPreset
import com.pafoid.skate.editor.settings.ViewportAspectStore
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiComboFlags

/** The viewport toolbar's aspect preview dropdown: the presets, the project's FIXED aspect and the notch simulation. */
class AspectPreviewCombo(private val strings: StringManager) {
    fun width(store: ViewportAspectStore, projectAspect: Float): Float =
        ImGui.calcTextSize(label(store.viewportAspect.preset, projectAspect)).x + ImGui.getFrameHeight() +
            ImGui.getStyle().framePaddingX * 2f

    fun render(store: ViewportAspectStore, projectAspect: Float) {
        val current = store.viewportAspect
        ImGui.setNextItemWidth(width(store, projectAspect))
        val open = ImGui.beginCombo(
            "##aspectPreview", label(current.preset, projectAspect), ImGuiComboFlags.HeightLargest,
        )
        Tooltips.show(strings, "tooltip.viewport_toolbar.aspect")
        if (!open) {
            // Only while closed: with the list open, ImGui's last item belongs to the list's window.
            UiProbe.item(
                ViewportToolbarLayout.probeKey(ToolbarButton.ASPECT),
                value = ViewportToolbarLayout.aspectProbeValue(current),
            )
            return
        }
        AspectPreviewChoices.entries(projectAspect).forEach { preset ->
            val selected = AspectPreviewChoices.isSelected(preset, current.preset, projectAspect)
            val text = label(preset, projectAspect)
            val picked = ImGui.selectable(text, selected)
            UiProbe.popupItem(text)
            if (picked) store.viewportAspect = AspectPreviewChoices.select(current, preset, projectAspect)
        }
        ImGui.separator()
        val safeLabel = strings.getString("lbl.viewport_aspect.safe_area")
        val toggled = ImGui.checkbox(safeLabel, current.simulateSafeArea)
        UiProbe.popupItem(safeLabel)
        if (toggled) {
            store.viewportAspect = current.copy(simulateSafeArea = !current.simulateSafeArea)
            ImGui.closeCurrentPopup()
        }
        Tooltips.show(strings, "tooltip.viewport_aspect.safe_area")
        ImGui.endCombo()
    }

    /** [preset] null is the project's aspect: `Project (16:9)`, or Free when the project has none. */
    fun label(preset: AspectPreset?, projectAspect: Float): String = when {
        preset == null && projectAspect > 0f ->
            strings.getString("lbl.viewport_aspect.project", AspectPreviewChoices.ratioText(projectAspect))
        preset == null || preset == AspectPreset.FREE -> strings.getString("lbl.viewport_aspect.free")
        preset.phone -> strings.getString("lbl.viewport_aspect.phone", preset.id)
        else -> preset.id
    }
}
