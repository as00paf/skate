package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.ui.actions.EditorViews
import imgui.ImGui

class FieldRefusals {
    private class Refusal(val shown: String, val message: String)

    private val byField = HashMap<String, Refusal>()
    private var failure: String? = null

    fun refuse(field: String, shown: String, message: String) {
        byField[field] = Refusal(shown, message)
    }

    fun <A> submit(operation: Operation<A>, args: A): OpResult? {
        clear()
        val result = EditorViews.run(operation, args)
        failure = (result as? OpResult.Failed)?.message
        return result
    }

    fun commit(field: String, shown: String, change: () -> Unit) {
        clear()
        change()
        failure?.let { refuse(field, shown, it) }
        failure = null
    }

    private fun clear() {
        byField.clear()
        failure = null
    }

    fun show(field: String, shown: String, probeKey: String): Boolean {
        val message = byField[field]?.takeIf { it.shown == shown }?.message ?: return false
        fieldWarning(probeKey, message)
        return true
    }

    fun showFailure(area: String) {
        val message = failure ?: return
        ImGui.pushTextWrapPos(0f)
        MImGui.errorText(message)
        ImGui.popTextWrapPos()
        UiProbe.item("$area.failure", message, value = message)
    }
}

internal fun fieldWarning(probeKey: String, message: String) {
    ImGui.pushTextWrapPos(0f)
    MImGui.warningText(message)
    ImGui.popTextWrapPos()
    UiProbe.item(probeKey, message, value = message)
}
