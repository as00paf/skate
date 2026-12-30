package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.operations.GameTextOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import imgui.ImGui

internal fun DefinitionFields.textKey(field: String, key: String, commit: (String) -> Unit) {
    text(field, key, commit)
    if (key.isEmpty()) return
    ImGui.pushID(field)
    ImGui.indent()
    val written = gameStrings.hasString(key)
    val shown = if (written) gameStrings.getString(key) else ""
    checkedText("$field${DefinitionFields.GAME_TEXT}", shown, { null }) { typed ->
        val language = EditorViews.session?.let { GameTextOps.shownLanguage(it, key) }
        refusals.submit(GameTextOps.set, GameTextOps.SetArgs(key, typed, language))
    }
    if (!written) fieldWarning("$area.field.$field.missing", strings.getString("definitions.text.missing", key))
    ImGui.unindent()
    ImGui.popID()
}
