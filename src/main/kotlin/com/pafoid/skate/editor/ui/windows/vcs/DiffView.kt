package com.pafoid.skate.editor.ui.windows.vcs

import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.theme.ThemeColors
import com.pafoid.skate.editor.vcs.DiffStyle
import com.pafoid.skate.editor.vcs.FileDiff
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import org.joml.Vector4f

private const val MIN_BANNER_EMS = 12f

internal fun bannerButton(color: Vector4f, text: String, label: String, enabled: Boolean = true): Boolean {
    val button = MImGui.buttonWidth(label) + ImGui.getStyle().itemSpacingX
    val textWidth = (ImGui.getContentRegionAvailX() - button).coerceAtLeast(ImGui.getFontSize() * MIN_BANNER_EMS)
    ImGui.pushTextWrapPos(ImGui.getCursorPosX() + textWidth)
    textColored(color, text)
    ImGui.popTextWrapPos()
    ImGui.sameLine()
    ImGui.beginDisabled(!enabled)
    val clicked = ImGui.smallButton(label)
    ImGui.endDisabled()
    return clicked
}

internal fun textColored(color: Vector4f, text: String) = ImGui.textColored(color.x, color.y, color.z, color.w, text)

object DiffView {
    fun render(strings: StringManager, diff: FileDiff?, emptyKey: String = "vcs.diff.none", sides: String? = null) {
        when (diff) {
            null -> EmptyState.nothingSelected(strings, emptyKey)
            is FileDiff.Binary -> {
                ImGui.textUnformatted(diff.path)
                sides?.let { ImGui.textDisabled(it) }
                val before = DiffStyle.size(diff.oldSize, strings)
                ImGui.textDisabled(strings.getString("vcs.diff.binary", before, DiffStyle.size(diff.newSize, strings)))
            }
            is FileDiff.Text -> {
                ImGui.textUnformatted(diff.path)
                sides?.let { ImGui.textDisabled(it) }
                ImGui.separator()
                if (diff.lines.isEmpty()) ImGui.textDisabled(strings.getString("vcs.diff.identical"))
                diff.lines.forEach { line ->
                    val style = DiffStyle.of(line.kind)
                    val color = DiffStyle.color(style.role, ThemeColors.current)
                    if (color != null) ImGui.pushStyleColor(ImGuiCol.Text, color.x, color.y, color.z, color.w)
                    ImGui.textUnformatted(style.prefix + line.text)
                    if (color != null) ImGui.popStyleColor()
                }
            }
        }
    }
}
