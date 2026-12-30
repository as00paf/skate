package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.NumberProblem
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.textBuffer
import com.pafoid.skate.editor.operations.DefinitionRename
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImString

class DefinitionFields(internal val strings: StringManager, internal val area: String) {
    private val texts = HashMap<String, ImString>()
    val refusals = FieldRefusals()

    fun tip(field: String) = Tooltips.showIfPresent(strings, "$area.field.$field.tooltip")

    private fun probe(field: String, value: String) {
        val key = "$area.field.$field"
        if (UiProbe.active) UiProbe.item(key, strings.getString(key), value = value)
    }

    fun decimal(field: String, value: Float, commit: (Float) -> Unit) =
        number(field, value, NumberText.FLOAT, commit = commit)

    internal fun whole(
        field: String,
        value: Int,
        limits: NumberProblem.OutOfRange? = null,
        commit: (Int) -> Unit,
    ) = number(field, value, NumberText.INT, limits, commit)

    internal fun <N : Number> number(
        field: String,
        value: N,
        type: NumberText<N>,
        limits: NumberProblem.OutOfRange? = null,
        commit: (N) -> Unit,
    ) {
        checkedText(field, value.toString(), { type.problem(strings, it, limits) }) { type.parse(it)?.let(commit) }
    }

    fun text(field: String, shown: String, commit: (String) -> Unit) {
        checkedText(field, shown, { null }, commit = commit)
    }

    internal fun checkedText(
        field: String,
        shown: String,
        problem: (String) -> String?,
        picker: IdPicker? = null,
        commit: (String) -> Unit,
    ): Boolean {
        val key = "$area.field.$field"
        val bufferKey = bufferKey(field)
        val buffer = texts.getOrPut(bufferKey) { textBuffer(shown) }
        fun accept(typed: String) {
            val message = if (typed == shown) null else problem(typed)
            if (message == null) {
                refusals.commit(bufferKey, shown) { if (typed != shown) commit(typed) }
            } else {
                refusals.refuse(bufferKey, shown, message)
            }
        }
        if (picker != null) ImGui.setNextItemWidth(ImGui.calcItemWidth() - ImGui.getFrameHeight())
        ImGui.inputText(if (picker == null) strings.label(key) else "###$key", buffer)
        probe(field, buffer.get())
        tip(field)
        if (ImGui.isItemDeactivatedAfterEdit()) {
            accept(buffer.get().trim())
        } else if (!ImGui.isItemActive()) {
            buffer.set(shown)
        }
        if (picker != null) {
            ImGui.sameLine(0f, 0f)
            picker.draw(key, ::accept)
            ImGui.sameLine(0f, ImGui.getStyle().itemInnerSpacingX)
            ImGui.text(strings.getString(key))
            tip(field)
        }
        return refusals.show(bufferKey, shown, "$key.refusal")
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
}

internal fun DefinitionFields.id(
    field: String,
    value: String,
    others: Collection<String>,
    commit: (String) -> Unit,
) {
    checkedText(field, value, { idProblem(strings, it, others) }, commit = commit)
}

private fun idProblem(strings: StringManager, typed: String, others: Collection<String>): String? = when {
    typed.isEmpty() -> strings.getString("definitions.id.blank")
    typed in others -> strings.getString("definitions.id.taken", typed)
    typed.any { it in DefinitionRename.RESERVED } ->
        strings.getString("definitions.id.reserved", DefinitionRename.RESERVED.toList().joinToString(" "))
    else -> null
}
