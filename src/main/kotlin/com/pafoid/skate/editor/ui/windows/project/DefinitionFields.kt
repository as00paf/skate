package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImString

class DefinitionFields(private val strings: StringManager, private val area: String) {
    private val texts = HashMap<String, ImString>()

    fun tip(field: String) = Tooltips.showIfPresent(strings, "$area.field.$field.tooltip")

    private fun probe(field: String, value: String) {
        val key = "$area.field.$field"
        if (UiProbe.active) UiProbe.item(key, strings.getString(key), value = value)
    }

    fun decimal(field: String, value: Float, commit: (Float) -> Unit) =
        text(field, value.toString()) { raw -> raw.toFloatOrNull()?.takeIf { it.isFinite() }?.let(commit) }

    fun whole(field: String, value: Int, commit: (Int) -> Unit) =
        text(field, value.toString()) { raw -> raw.toIntOrNull()?.let(commit) }

    fun text(field: String, shown: String, commit: (String) -> Unit) {
        val buffer = texts.getOrPut(bufferKey(field)) { ImString(shown, TEXT_LIMIT) }
        ImGui.inputText(strings.label("$area.field.$field"), buffer)
        probe(field, buffer.get())
        tip(field)
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(buffer.get().trim())
        } else if (!ImGui.isItemActive()) {
            buffer.set(shown)
        }
    }

    fun flag(field: String, value: Boolean, commit: (Boolean) -> Unit) {
        val clicked = ImGui.checkbox(strings.label("$area.field.$field"), value)
        probe(field, if (value) "on" else "off")
        tip(field)
        if (clicked) commit(!value)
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
