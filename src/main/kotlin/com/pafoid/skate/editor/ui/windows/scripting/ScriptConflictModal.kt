package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.imgui.EditorModal
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.ModalPriority
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.scripting.ScriptConflicts
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

class ScriptConflictModal(strings: StringManager, private val conflicts: ScriptConflicts) :
    EditorModal(strings, Icons.FILE_CODE, minWidth = 420f) {
    override val titleKey = "dialog.script_conflict.title"

    override val wantsOpen: Boolean get() = conflicts.current != null

    override val priority = ModalPriority.CONFLICT

    override fun content() {
        val document = conflicts.current?.document ?: return
        ImGui.pushTextWrapPos(ImGui.getFontSize() * 30f)
        ImGui.textWrapped(strings.getString("dialog.script_conflict.message", document.name))
        Tooltips.always(document.file.path)
        ImGui.popTextWrapPos()
    }

    override fun buttons() = listOf(
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { conflicts.cancel() },
        FooterButton("btn.script_conflict.load_theirs", FooterButton.Role.SECONDARY) { conflicts.loadTheirs() },
        FooterButton("btn.script_conflict.keep_mine", FooterButton.Role.SECONDARY) { conflicts.keepMine() },
    )
}
