package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.imgui.data.UiConstants.OVERLAY_PADDING
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

class ViewportOverlays(
    private val settingsManager: EditorSettingsManager,
    private val strings: StringManager,
) {

    fun render(toolbarFreeRow: FloatArray, imageRect: FloatArray) {
        if (imageRect[2] <= 0f || imageRect[3] <= 0f) return
        val settings = settingsManager.editorSettings
        fun text(fps: Float) =
            FpsOverlayLayout.text(fps, settings.showFpsCounter, settings.showFrameTime, strings::getString)
        val text = text(ImGui.getIO().framerate) ?: return
        val size = ImGui.calcTextSize(text)
        val width = maxOf(size.x, ImGui.calcTextSize(text(FpsOverlayLayout.WIDEST_FPS).orEmpty()).x)
        val panel = FpsOverlayLayout.panel(toolbarFreeRow, imageRect, width, size.y, OVERLAY_PADDING)
        val draw = ImGui.getWindowDrawList()
        val bg = FpsOverlayLayout.PANEL_COLOR
        draw.addRectFilled(panel[0], panel[1], panel[2], panel[3], ImGui.getColorU32(bg[0], bg[1], bg[2], bg[3]), FpsOverlayLayout.ROUNDING)
        val fg = FpsOverlayLayout.TEXT_COLOR
        draw.addText(panel[0] + FpsOverlayLayout.INNER_PADDING_X, panel[1] + FpsOverlayLayout.INNER_PADDING_Y,
            ImGui.getColorU32(fg[0], fg[1], fg[2], fg[3]), text)
    }
}
