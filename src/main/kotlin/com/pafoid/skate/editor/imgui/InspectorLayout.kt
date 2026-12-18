package com.pafoid.skate.editor.imgui

import kotlin.math.floor

object InspectorLayout {
    const val LABEL_FRACTION = 0.4f
    const val MIN_LABEL_EMS = 4f
    const val MAX_LABEL_EMS = 15f

    /** The narrowest the value side of a two-column row may be; narrower stacks the row. */
    const val MIN_CONTROL_EMS = 9f

    /** The narrowest a single number field may be (about 4 digits); narrower puts each axis on its own line. */
    const val MIN_FIELD_EMS = 3f

    data class Row(val stacked: Boolean, val labelWidth: Float)

    fun row(available: Float, fontSize: Float): Row {
        val label = (available * LABEL_FRACTION).coerceIn(fontSize * MIN_LABEL_EMS, fontSize * MAX_LABEL_EMS)
        val stacked = available - label < fontSize * MIN_CONTROL_EMS
        return Row(stacked, if (stacked) 0f else label)
    }

    /**
     * A row whose control needs [control] pixels on one line (a vector's axes): the label column gives way, down to
     * [MIN_LABEL_EMS], before the row stacks, so the control keeps its single line at the default dock width.
     */
    fun row(available: Float, fontSize: Float, control: Float): Row {
        val normal = row(available, fontSize)
        val need = maxOf(control, fontSize * MIN_CONTROL_EMS)
        if (!normal.stacked && available - normal.labelWidth >= need) return normal
        // ImGui snaps the value column's start to a whole pixel: a pixel of slack keeps the control its [need].
        val compact = floor(available - need - SNAP_SLACK)
        return if (compact >= fontSize * MIN_LABEL_EMS) Row(false, compact) else Row(true, 0f)
    }

    private const val SNAP_SLACK = 1f

    /** The narrowest [count] axes fit on one line: a reset button and a [minField] number field each. */
    fun axesWidth(count: Int, buttonWidth: Float, spacing: Float, minField: Float): Float =
        count * (buttonWidth + minField) + (count - 1) * spacing

    /** An axis reset button's width, in ems: room for its letter, narrow enough to leave the numbers their space. */
    const val AXIS_BUTTON_EMS = 1.2f

    /**
     * [count] axis fields (a reset button then a number field each, [spacing] between axes) in [available] pixels:
     * on one line when each field gets at least [minField] (at least [MIN_FIELD_EMS]), else one axis per line.
     */
    data class Axes(val oneLine: Boolean, val fieldWidth: Float)

    fun axes(available: Float, count: Int, buttonWidth: Float, spacing: Float, minField: Float): Axes {
        val oneLine = (available - count * buttonWidth - (count - 1) * spacing) / count
        if (oneLine >= minField - SNAP_SLACK) return Axes(true, oneLine)
        return Axes(false, (available - buttonWidth).coerceAtLeast(minField))
    }

    fun fit(label: String, maxWidth: Float, width: (String) -> Float): String {
        if (width(label) <= maxWidth) return label
        var end = label.length
        while (end > 0 && width(label.substring(0, end) + ELLIPSIS) > maxWidth) end--
        return if (end == 0) ELLIPSIS else label.substring(0, end).trimEnd() + ELLIPSIS
    }

    const val ELLIPSIS = "..."

    data class Field(
        val id: String,
        val minX: Float,
        val maxX: Float,
        val areaMinX: Float,
        val areaMaxX: Float,
        val minY: Float = 0f,
    )

    /** Test hook: when set, every row and axis field reports where it was drawn (the layout guard tests). */
    @Volatile
    var probe: ((Field) -> Unit)? = null

    /**
     * Test hook: every standard window reports, right after `begin`, how much wider than itself its content was last
     * frame (`getScrollMaxX`).
     */
    @Volatile
    var windowProbe: ((window: String, overflowX: Float) -> Unit)? = null
}
