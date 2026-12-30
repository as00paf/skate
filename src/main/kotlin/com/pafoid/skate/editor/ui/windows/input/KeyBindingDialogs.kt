package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.commands.input.BindingOperation
import com.pafoid.skate.editor.imgui.EditorModal
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.ActionConflict
import com.pafoid.skate.engine.input.ConflictResolution
import imgui.ImGui

class BindingConflictDialog(
    strings: StringManager,
    private val nameOf: (String) -> String,
    private val send: (BindingOperation) -> Unit,
) : EditorModal(strings) {
    private class Pending(val operation: BindingOperation.Rebind, val conflicts: List<ActionConflict>) {
        val isDuplicate = conflicts.any { it.actionId == operation.id }
    }

    private var pending: Pending? = null

    override val titleKey = "lbl.keybindings.conflict_title"

    override val wantsOpen: Boolean get() = pending != null

    fun ask(operation: BindingOperation.Rebind, conflicts: List<ActionConflict>) {
        pending = Pending(operation, conflicts)
    }

    override fun content() {
        val shown = pending ?: return
        ImGui.text(strings.getString("lbl.keybindings.conflict_intro"))
        val input = ActionBindingsModel.label(shown.operation.binding, strings)
        shown.conflicts.map { it.actionId }.distinct().forEach { ImGui.bulletText("${nameOf(it)} ($input)") }
    }

    override fun buttons(): List<FooterButton> = buildList {
        add(FooterButton("btn.cancel", FooterButton.Role.CANCEL) { pending = null })
        val shown = pending ?: return@buildList
        if (shown.operation.index != null) {
            val key = if (shown.isDuplicate) "btn.keybindings.duplicate_swap" else "btn.keybindings.conflict_swap"
            add(FooterButton(key, FooterButton.Role.SECONDARY) { resolve(shown, ConflictResolution.SWAP) })
        }
        if (!shown.isDuplicate) {
            val key = "btn.keybindings.conflict_unbind"
            add(FooterButton(key, FooterButton.Role.SECONDARY) { resolve(shown, ConflictResolution.UNBIND_OTHERS) })
        }
    }

    private fun resolve(shown: Pending, resolution: ConflictResolution) {
        pending = null
        send(shown.operation.copy(resolution = resolution))
    }
}

class DeleteActionDialog(
    strings: StringManager,
    private val nameOf: (String) -> String,
    private val delete: (String) -> Unit,
) : EditorModal(strings) {
    private var pending: String? = null

    override val titleKey = "lbl.keybindings.delete_title"

    override val wantsOpen: Boolean get() = pending != null

    fun ask(id: String) {
        pending = id
    }

    override fun content() {
        val id = pending ?: return
        ImGui.text(strings.getString("msg.keybindings.delete_confirm", nameOf(id)))
        ImGui.textDisabled(strings.getString("msg.keybindings.delete_scripts"))
    }

    override fun buttons() = listOf(
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { pending = null },
        FooterButton("menu.keybindings.delete", FooterButton.Role.DANGER) {
            pending?.let(delete)
            pending = null
        },
    )
}
