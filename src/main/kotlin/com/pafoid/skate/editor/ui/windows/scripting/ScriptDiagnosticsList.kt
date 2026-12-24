package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.scripting.DiagnosticSource
import com.pafoid.skate.editor.scripting.ScriptDiagnostic
import com.pafoid.skate.editor.scripting.ScriptDocument
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

internal object ScriptDiagnosticsList {
    fun render(strings: StringManager, doc: ScriptDocument, onPick: (line: Int) -> Unit) {
        ImGui.separator()
        if (doc.diagnostics.isEmpty()) {
            ImGui.textDisabled(strings.getString("lbl.script_editor.no_errors"))
            return
        }
        ImGui.text(strings.getString("lbl.script_editor.errors", doc.diagnostics.size))
        ImGui.beginChild("##script_errors", 0f, 0f, true)
        doc.diagnostics.forEachIndexed { index, d ->
            if (ImGui.selectable("${row(strings, doc, d)}##err$index", false)) d.line?.let(onPick)
        }
        ImGui.endChild()
    }

    private fun row(strings: StringManager, doc: ScriptDocument, d: ScriptDiagnostic): String {
        val where = d.line?.let { ":$it" + (d.column?.let { c -> ":$c" } ?: "") }.orEmpty()
        val compile = d.source == DiagnosticSource.COMPILE
        val tag = strings.getString(if (compile) "lbl.script_editor.compile" else "lbl.script_editor.runtime")
        return "[$tag] ${doc.name}$where  ${d.message.lineSequence().first()}"
    }
}
