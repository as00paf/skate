package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImString

class DefinitionFields(private val strings: StringManager, private val area: String) {
    private val texts = HashMap<String, ImString>()

    fun tip(field: String) = Tooltips.showIfPresent(strings, "$area.field.$field.tooltip")

    fun text(field: String, value: String, commit: (String) -> Unit) {
        val buffer = texts.getOrPut(bufferKey(field)) { ImString(value, TEXT_LIMIT) }
        ImGui.inputText(strings.label("$area.field.$field"), buffer)
        tip(field)
        if (ImGui.isItemDeactivatedAfterEdit()) commit(buffer.get()) else if (!ImGui.isItemActive()) buffer.set(value)
    }

    fun decimal(field: String, value: Float, commit: (Float) -> Unit) =
        number(field, value.toString()) { raw -> raw.toFloatOrNull()?.takeIf { it.isFinite() }?.let(commit) }

    fun whole(field: String, value: Int, commit: (Int) -> Unit) =
        number(field, value.toString()) { raw -> raw.toIntOrNull()?.let(commit) }

    private fun number(field: String, shown: String, commit: (String) -> Unit) {
        val buffer = texts.getOrPut(bufferKey(field)) { ImString(shown, TEXT_LIMIT) }
        ImGui.inputText(strings.label("$area.field.$field"), buffer)
        tip(field)
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(buffer.get().trim())
        } else if (!ImGui.isItemActive()) {
            buffer.set(shown)
        }
    }

    fun flag(field: String, value: Boolean, commit: (Boolean) -> Unit) {
        if (ImGui.checkbox(strings.label("$area.field.$field"), value)) commit(!value)
        tip(field)
    }

    fun <T : Enum<T>> choice(field: String, value: T, options: List<T>, commit: (T) -> Unit) {
        val key = "$area.field.$field"
        MImGui.combo(key, strings.label(key), strings.getString("$area.$field.${value.name}")) {
            for (option in options) {
                val entry = "${strings.getString("$area.$field.${option.name}")}###$area.$field.${option.name}"
                if (MImGui.comboItem(entry, option == value)) commit(option)
            }
        }
        tip(field)
    }

    private fun bufferKey(field: String) = ImGui.getID(field).toString()

    private companion object {
        const val TEXT_LIMIT = 256
    }
}
