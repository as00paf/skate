package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.components.FieldRange
import imgui.ImGui
import imgui.type.ImDouble
import imgui.type.ImFloat
import imgui.type.ImLong

@Suppress("LongParameterList", "TooManyFunctions")
internal object NumberFields {
    private const val DECIMALS = "%.3f"

    private class Cell(val range: FieldRange, val read: () -> List<Number>, val write: (List<Number>) -> Unit)

    private val starts = HashMap<Int, List<Number>>()

    fun dragFloat(
        id: String, values: FloatArray, speed: Float = 1f, min: Float = 0f, max: Float = 0f, format: String = DECIMALS,
    ): Boolean = floats(id, values, between(min, max)) { ImGui.dragFloat(id, values, speed, min, max, format) }

    fun dragFloat2(
        id: String, values: FloatArray, speed: Float = 1f, min: Float = 0f, max: Float = 0f, format: String = DECIMALS,
    ): Boolean = floats(id, values, between(min, max)) { ImGui.dragFloat2(id, values, speed, min, max, format) }

    fun dragFloat3(
        id: String, values: FloatArray, speed: Float = 1f, min: Float = 0f, max: Float = 0f, format: String = DECIMALS,
    ): Boolean = floats(id, values, between(min, max)) { ImGui.dragFloat3(id, values, speed, min, max, format) }

    fun dragFloat4(
        id: String, values: FloatArray, speed: Float = 1f, min: Float = 0f, max: Float = 0f, format: String = DECIMALS,
    ): Boolean = floats(id, values, between(min, max)) { ImGui.dragFloat4(id, values, speed, min, max, format) }

    fun sliderFloat(id: String, values: FloatArray, min: Float, max: Float, format: String = DECIMALS): Boolean =
        floats(id, values, between(min, max)) { ImGui.sliderFloat(id, values, min, max, format) }

    fun dragInt(id: String, values: IntArray, speed: Float = 1f, min: Int = 0, max: Int = 0): Boolean {
        val range = if (min < max) FieldRange(min.toDouble(), max.toDouble(), 0.0) else FieldRange.NONE
        return ints(id, values, range) { ImGui.dragInt(id, values, speed, min, max) }
    }

    fun inputFloat(id: String, value: ImFloat, format: String): Boolean =
        guarded(id, Cell(FieldRange.NONE, { listOf(value.get()) }, { value.set(it[0].toFloat()) })) {
            ImGui.inputFloat(id, value, 0f, 0f, format)
        }

    fun inputDouble(
        id: String, value: ImDouble, range: FieldRange = FieldRange.NONE, format: String = "%.6f",
    ): Boolean = guarded(id, Cell(range, { listOf(value.get()) }, { value.set(it[0].toDouble()) })) {
        ImGui.inputDouble(id, value, 0.0, 0.0, format)
    }

    fun inputLong(id: String, value: ImLong, range: FieldRange): Boolean =
        guarded(id, Cell(range, { listOf(value.get()) }, { value.set(it[0].toLong()) })) {
            ImGui.inputScalar(id, value)
        }

    fun floats(
        id: String, values: FloatArray, range: FieldRange, usable: (Float) -> Boolean = { true }, widget: () -> Boolean,
    ): Boolean = guarded(
        id,
        Cell(range, { values.toList() }, { it.forEachIndexed { i, v -> values[i] = v.toFloat() } }),
        { values.all(usable) },
        widget,
    )

    fun ints(id: String, values: IntArray, range: FieldRange, widget: () -> Boolean): Boolean = guarded(
        id,
        Cell(range, { values.toList() }, { it.forEachIndexed { i, v -> values[i] = v.toInt() } }),
        widget = widget,
    )

    private fun guarded(label: String, cell: Cell, usable: () -> Boolean = { true }, widget: () -> Boolean): Boolean {
        val id = ImGui.getID(label)
        val before = cell.read()
        var changed = widget()
        if (ImGui.isItemActivated()) starts[id] = before
        if (changed) {
            val typed = cell.read()
            val problem = typed.firstNotNullOfOrNull(cell.range::problem)
                ?: NumberProblem.NotFinite.takeUnless { usable() }
            NumberFieldFeedback.typed(id, problem)
            if (problem != null) {
                val kept = starts[id] ?: before
                cell.write(kept)
                changed = kept != before
            }
        }
        NumberFieldFeedback.afterField(id)
        if (ImGui.isItemDeactivated()) starts.remove(id)
        return changed
    }

    private fun between(min: Float, max: Float) =
        if (min < max) FieldRange(min.toDouble(), max.toDouble(), 0.0) else FieldRange.NONE
}
