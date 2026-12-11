package com.pafoid.skate.editor.imgui

import imgui.ImGui

/**
 * A field followed by buttons on the same row: a texture combo and its Delete, the Animator's controller combo and its
 * buttons, a list item and its Remove.
 */
object TrailingButtons {
    /** The narrowest a field gets before its buttons wrap, in multiples of the font size. */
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

    /**
     * Whether the button [buttonWidth] wide still fits on the current line after an item ending at [lineEndX], with
     * the row's right edge at [rightX]; when not it starts the next line.
     */
    fun fitsOnLine(lineEndX: Float, buttonWidth: Float, itemSpacingX: Float, rightX: Float): Boolean =
        lineEndX + itemSpacingX + buttonWidth <= rightX + 0.5f

    /**
     * Sets the width of the next item (the field) so the buttons labelled [buttonLabels] fit after it, and returns the
     * [Row] to call [Row.next] on before each button.
     */
    fun begin(vararg buttonLabels: String, fieldLabel: String? = null): Row {
        val style = ImGui.getStyle()
        val widths = buttonLabels.map { buttonWidth(ImGui.calcTextSize(it, true).x, style.framePaddingX) }
        val labelText = fieldLabel?.let { ImGui.calcTextSize(it, true).x } ?: 0f
        val labelWidth = if (labelText > 0f) labelText + style.itemInnerSpacingX else 0f
        val available = ImGui.getContentRegionAvailX()
        val rightX = ImGui.getCursorScreenPosX() + available
        val layout = layout(available, widths, labelWidth, style.itemSpacingX, ImGui.getFontSize() * MIN_FIELD_EMS)
        ImGui.setNextItemWidth(layout.fieldWidth)
        return Row(widths, layout, rightX)
    }

    class Row internal constructor(private val widths: List<Float>, val layout: Layout, private val rightX: Float) {
        private var index = 0

        /** Call right before drawing the next button: keeps it on the field's line, or wraps it, so it is never cut. */
        fun next() {
            val width = widths.getOrElse(index) { 0f }
            val first = index == 0
            index++
            // The first button of a wrapped row starts the next line; the others follow while they fit.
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
