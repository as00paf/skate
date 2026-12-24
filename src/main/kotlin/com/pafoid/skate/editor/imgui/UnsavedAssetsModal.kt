package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

class UnsavedAssetsModal(
    strings: StringManager,
    private val closeGuard: CloseGuard,
    private val tabsGuard: CloseGuard,
) : EditorModal(strings, Icons.SAVE, minWidth = 420f) {
    private val closesTabs: Boolean get() = closeGuard.pending == null && tabsGuard.pending != null
    private val guard: CloseGuard get() = if (closesTabs) tabsGuard else closeGuard

    override val titleKey = "dialog.unsaved_assets.title"

    override val wantsOpen: Boolean get() = guard.pending != null

    override fun content() {
        val target = guard.pending ?: return
        ImGui.pushTextWrapPos(ImGui.getFontSize() * 30f)
        ImGui.textWrapped(strings.getString(messageKey(target)))
        ImGui.popTextWrapPos()
        ImGui.spacing()
        val failed = guard.failed.map { it.kind to it.id }.toSet()
        for (asset in guard.unsaved()) {
            val kind = strings.getString("lbl.unsaved_assets.kind.${asset.kind.key}")
            ImGui.bulletText("${asset.name} ($kind)")
            Tooltips.always(asset.id)
            if ((asset.kind to asset.id) in failed) {
                ImGui.sameLine()
                MImGui.errorText(strings.getString("lbl.unsaved_assets.not_saved"))
            }
        }
        if (guard.failed.isNotEmpty()) {
            ImGui.spacing()
            ImGui.pushTextWrapPos(ImGui.getFontSize() * 30f)
            MImGui.errorText(strings.getString(saveFailedKey(target)))
            ImGui.popTextWrapPos()
        }
    }

    private fun messageKey(target: CloseTarget) =
        if (closesTabs) "dialog.unsaved_assets.message_scenes" else closeMessageKey(target)

    private fun closeMessageKey(target: CloseTarget) = when (target) {
        CloseTarget.EDITOR -> "dialog.unsaved_assets.message_editor"
        CloseTarget.PROJECT -> "dialog.unsaved_assets.message_project"
        CloseTarget.EXPORT -> "dialog.unsaved_assets.message_export"
    }

    private fun saveFailedKey(target: CloseTarget) = when (target) {
        CloseTarget.EXPORT -> "dialog.unsaved_assets.save_failed_export"
        else -> "dialog.unsaved_assets.save_failed"
    }

    override fun buttons() = when {
        guard.pending == CloseTarget.EXPORT ->
            buttons("btn.unsaved_assets.export_without", "btn.unsaved_assets.save_and_export")
        closesTabs && guard.unsaved().size == 1 -> buttons("btn.unsaved_assets.discard", "btn.unsaved_assets.save")
        else -> buttons("btn.unsaved_assets.discard", "btn.unsaved_assets.save_all")
    }

    private fun buttons(withoutSavingKey: String, saveKey: String) = listOf(
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { guard.cancel() },
        FooterButton(withoutSavingKey, FooterButton.Role.SECONDARY) { guard.discard() },
        FooterButton(saveKey, FooterButton.Role.PRIMARY, closes = false) {
            if (guard.saveAll()) ImGui.closeCurrentPopup()
        },
    )
}
