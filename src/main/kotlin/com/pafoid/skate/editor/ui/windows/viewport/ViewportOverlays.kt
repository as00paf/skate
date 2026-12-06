package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.imgui.data.UiConstants.OVERLAY_PADDING
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.ImVec2

class ViewportOverlays(
    private val settingsManager: EditorSettingsManager,
    private val strings: StringManager,
) {

    /** [imageRect] is the game image as (x, y, width, height) in screen space. */
    fun render(imageRect: FloatArray) {
        renderFpsOverlay(imageRect[0], imageRect[1], imageRect[2], imageRect[3])
    }

    /**
     * The counter sits in the top-left corner of the game image itself (EDT-103), so it follows every dock layout.
     * Standard stats-overlay style (EDT-133): a dark translucent rounded panel with white text at the UI font size.
     */
    private fun renderFpsOverlay(imageX: Float, imageY: Float, imageW: Float, imageH: Float) {
        if (imageW <= 0f || imageH <= 0f) return
        val settings = settingsManager.editorSettings
        val text = FpsOverlayLayout.text(ImGui.getIO().framerate, settings.showFpsCounter, settings.showFrameTime, strings::getString) ?: return
        val size = ImVec2()
        ImGui.calcTextSize(size, text)
        val panel = FpsOverlayLayout.panel(imageX, imageY, imageW, imageH, size.x, size.y, OVERLAY_PADDING)
        val draw = ImGui.getWindowDrawList()
        val bg = FpsOverlayLayout.PANEL_COLOR
        draw.addRectFilled(panel[0], panel[1], panel[2], panel[3], ImGui.getColorU32(bg[0], bg[1], bg[2], bg[3]), FpsOverlayLayout.ROUNDING)
        val fg = FpsOverlayLayout.TEXT_COLOR
        draw.addText(panel[0] + FpsOverlayLayout.INNER_PADDING_X, panel[1] + FpsOverlayLayout.INNER_PADDING_Y,
            ImGui.getColorU32(fg[0], fg[1], fg[2], fg[3]), text)
    }
}
