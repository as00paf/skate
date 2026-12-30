package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.operations.DefinitionRename
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

class FieldRefusals {
    private class Refusal(val shown: String, val message: String)

    private val byField = HashMap<String, Refusal>()

    fun refuse(field: String, shown: String, message: String) {
        byField[field] = Refusal(shown, message)
    }

    fun clear() = byField.clear()

    fun show(field: String, shown: String, probeKey: String) {
        val message = byField[field]?.takeIf { it.shown == shown }?.message ?: return
        ImGui.pushTextWrapPos(0f)
        MImGui.warningText(message)
        ImGui.popTextWrapPos()
        UiProbe.item(probeKey, message, value = message)
    }
}

internal fun idProblem(strings: StringManager, typed: String, others: Collection<String>): String? = when {
    typed.isEmpty() -> strings.getString("definitions.id.blank")
    typed in others -> strings.getString("definitions.id.taken", typed)
    typed.any { it in DefinitionRename.RESERVED } ->
        strings.getString("definitions.id.reserved", DefinitionRename.RESERVED.toList().joinToString(" "))
    else -> null
}
