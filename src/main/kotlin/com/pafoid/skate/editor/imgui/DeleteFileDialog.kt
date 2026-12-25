package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.project.DeleteFileConfirmation
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

private const val KEY = "dialog.delete_file"

class DeleteFileDialog(
    strings: StringManager,
    private val confirmation: DeleteFileConfirmation,
) : EditorModal(strings, Icons.TRASH) {

    override val titleKey = "$KEY.title"

    override val wantsOpen: Boolean get() = confirmation.pending?.isShown == true

    override fun content() {
        val request = confirmation.pending
        if (request == null) {
            ImGui.closeCurrentPopup()
            return
        }
        ImGui.pushTextWrapPos(ImGui.getFontSize() * 32f)
        val users = request.users
        if (users == null) {
            ImGui.textUnformatted(strings.getString("$KEY.searching", request.file.name))
        } else {
            ImGui.textUnformatted(strings.getString("$KEY.used", request.file.name))
            users.take(SHOWN_USERS).forEach {
                ImGui.bullet()
                ImGui.textUnformatted(it)
            }
            val more = users.size - SHOWN_USERS
            if (more > 0) ImGui.textDisabled(strings.getString("$KEY.more", more))
            ImGui.spacing()
            ImGui.textWrapped(strings.getString("$KEY.effect"))
            ImGui.textDisabled(strings.getString("dialog.delete_objects.undo_hint", EditorShortcuts.UNDO.display()))
        }
        ImGui.popTextWrapPos()
    }

    override fun buttons() = listOf(
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { confirmation.pending?.cancel() },
        FooterButton("$KEY.delete", FooterButton.Role.DANGER, enabled = confirmation.pending?.users != null) {
            confirmation.pending?.confirm()
        },
    )

    private companion object {
        const val SHOWN_USERS = 5
    }
}
