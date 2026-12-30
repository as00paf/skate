package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.operations.DiskConflictKind
import com.pafoid.skate.editor.systems.DiskConflicts
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

class DiskConflictModal(strings: StringManager, private val conflicts: DiskConflicts) :
    EditorModal(strings, Icons.FILE_CODE, minWidth = 420f) {
    override val titleKey = "dialog.disk_conflict.title"

    override val wantsOpen: Boolean get() = conflicts.current != null

    override val priority = ModalPriority.CONFLICT

    override fun content() {
        val conflict = conflicts.current ?: return
        ImGui.pushTextWrapPos(ImGui.getFontSize() * 30f)
        ImGui.textWrapped(strings.getString(messageKey(conflict.kind), conflict.file.name))
        Tooltips.always(conflict.file.path)
        ImGui.popTextWrapPos()
    }

    private fun messageKey(kind: DiskConflictKind) = when (kind) {
        DiskConflictKind.SCRIPT -> "dialog.disk_conflict.message_script"
        DiskConflictKind.SCENE -> "dialog.disk_conflict.message_scene"
        DiskConflictKind.PREFAB -> "dialog.disk_conflict.message_prefab"
        DiskConflictKind.PROJECT -> "dialog.disk_conflict.message_project"
    }

    override fun buttons() = listOf(
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { conflicts.cancel() },
        FooterButton("btn.disk_conflict.load_theirs", FooterButton.Role.SECONDARY) { conflicts.loadTheirs() },
        FooterButton("btn.disk_conflict.keep_mine", FooterButton.Role.SECONDARY) { conflicts.keepMine() },
    )
}
