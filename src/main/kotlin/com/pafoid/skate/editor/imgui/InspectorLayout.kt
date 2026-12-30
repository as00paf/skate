package com.pafoid.skate.editor.imgui

import kotlin.math.floor

object InspectorLayout {
    const val LABEL_FRACTION = 0.4f
    const val MIN_LABEL_EMS = 4f
    const val MAX_LABEL_EMS = 15f

    const val MIN_CONTROL_EMS = 9f

    const val MIN_FIELD_EMS = 3f

    data class Row(val stacked: Boolean, val labelWidth: Float)

    fun row(available: Float, fontSize: Float): Row {
        val label = (available * LABEL_FRACTION).coerceIn(fontSize * MIN_LABEL_EMS, fontSize * MAX_LABEL_EMS)
        val stacked = available - label < fontSize * MIN_CONTROL_EMS
        return Row(stacked, if (stacked) 0f else label)
    }

    fun wholeLabels(available: Float, fontSize: Float, widest: Float): Row {
        val normal = row(available, fontSize)
        if (normal.stacked || widest <= normal.labelWidth) return normal
        return Row(false, widest.coerceAtMost(widestLabel(available, fontSize)))
    }

    fun widestLabel(available: Float, fontSize: Float): Float =
        maxOf(row(available, fontSize).labelWidth, floor(available - fontSize * MIN_CONTROL_EMS))

    fun row(available: Float, fontSize: Float, control: Float): Row {
        val normal = row(available, fontSize)
        val need = maxOf(control, fontSize * MIN_CONTROL_EMS)
        if (!normal.stacked && available - normal.labelWidth >= need) return normal
        val compact = floor(available - need - SNAP_SLACK)
        return if (compact >= fontSize * MIN_LABEL_EMS) Row(false, compact) else Row(true, 0f)
    }

    private const val SNAP_SLACK = 1f

    fun axesWidth(count: Int, buttonWidth: Float, spacing: Float, minField: Float): Float =
        count * (buttonWidth + minField) + (count - 1) * spacing

    const val AXIS_BUTTON_EMS = 1.2f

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

    fun isAmbiguous(label: String, shown: String, sharedPrefix: Int): Boolean =
        shown != label && shown.length - ELLIPSIS.length - MIN_DISTINCT < sharedPrefix

    private const val MIN_DISTINCT = 3

    const val ELLIPSIS = "..."

    data class Field(
        val id: String,
        val minX: Float,
        val maxX: Float,
        val areaMinX: Float,
        val areaMaxX: Float,
        val minY: Float = 0f,
    )

    @Volatile
    var probe: ((Field) -> Unit)? = null

    @Volatile
    var windowProbe: ((window: String, overflowX: Float) -> Unit)? = null
}
