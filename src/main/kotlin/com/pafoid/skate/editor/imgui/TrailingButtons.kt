package com.pafoid.skate.editor.imgui

import imgui.ImGui

object TrailingButtons {
    const val MIN_FIELD_EMS = 6f

    data class Layout(val fieldWidth: Float, val wrapped: Boolean)

    fun buttonWidth(textWidth: Float, framePaddingX: Float): Float = textWidth + framePaddingX * 2f

    fun layout(available: Float, buttonWidths: List<Float>, labelWidth: Float, itemSpacingX: Float, minFieldWidth: Float): Layout {
        val buttons = buttonWidths.sumOf { (it + itemSpacingX).toDouble() }.toFloat()
        val oneLine = available - labelWidth - buttons
        return if (buttonWidths.isEmpty() || oneLine >= minFieldWidth) {
            Layout(oneLine.coerceAtLeast(1f), false)
        } else {
            Layout((available - labelWidth).coerceAtLeast(1f), true)
        }
    }

    fun fitsOnLine(lineEndX: Float, buttonWidth: Float, itemSpacingX: Float, rightX: Float): Boolean =
        lineEndX + itemSpacingX + buttonWidth <= rightX + 0.5f

    fun begin(vararg buttonLabels: String, fieldLabel: String? = null, fieldText: String? = null): Row {
        val style = ImGui.getStyle()
        val widths = buttonLabels.map { buttonWidth(ImGui.calcTextSize(it, true).x, style.framePaddingX) }
        val labelText = fieldLabel?.let { ImGui.calcTextSize(it, true).x } ?: 0f
        val labelWidth = if (labelText > 0f) labelText + style.itemInnerSpacingX else 0f
        val available = ImGui.getContentRegionAvailX()
        val rightX = ImGui.getCursorScreenPosX() + available
        val minField = ImGui.getFontSize() * MIN_FIELD_EMS
        val wholeText = fieldText?.let { MImGui.fieldWidth(minField, it) }
            ?.takeIf { it <= available - labelWidth } ?: minField
        val layout = layout(available, widths, labelWidth, style.itemSpacingX, wholeText)
        ImGui.setNextItemWidth(layout.fieldWidth)
        return Row(widths, layout, rightX)
    }

    class Row internal constructor(private val widths: List<Float>, val layout: Layout, private val rightX: Float) {
        private var index = 0

        fun next() {
            val width = widths.getOrElse(index) { 0f }
            val first = index == 0
            index++
            val sameLine = !(first && layout.wrapped) && fitsOnLine(ImGui.getItemRectMaxX(), width, ImGui.getStyle().itemSpacingX, rightX)
            if (sameLine) ImGui.sameLine()
            placed?.let { record ->
                val x = ImGui.getCursorScreenPosX()
                val clip = ImGui.getWindowDrawList()
                record(Placed(x, x + width, clip.clipRectMinX, clip.clipRectMaxX))
            }
        }
    }

    data class Placed(val minX: Float, val maxX: Float, val clipMinX: Float, val clipMaxX: Float)

    @Volatile
    var placed: ((Placed) -> Unit)? = null
}
