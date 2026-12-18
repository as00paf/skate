package com.pafoid.skate.editor.ui.windows.play

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.events.PlayChangesAction
import com.pafoid.skate.editor.imgui.DialogFooter
import com.pafoid.skate.editor.imgui.EditorDialog
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.systems.playchanges.PlayChange
import com.pafoid.skate.editor.systems.playchanges.PlayChangesReview
import com.pafoid.skate.engine.core.Engine
import imgui.ImGui
import imgui.flag.ImGuiTableColumnFlags
import imgui.flag.ImGuiTableFlags

/**
 * Shown on Stop when fields were edited in Play: each row keeps its Play value in the edit scene or lets it go. Keep
 * is one undo step; closing the dialog discards what is left.
 */
class PlayChangesDialog(
    private val engine: Engine,
    private val review: PlayChangesReview,
) : EditorDialog(NAME, engine.stringManager, 760f, 340f) {
    private val strings = engine.stringManager

    override val icon: String = Icons.PLAY

    override fun content() {
        val rows = review.rows
        if (rows.isEmpty()) {
            close()
            return
        }
        ImGui.textWrapped(strings.getString("play_changes.intro", rows.size))
        ImGui.spacing()
        val flags = ImGuiTableFlags.RowBg or ImGuiTableFlags.BordersInnerH or ImGuiTableFlags.SizingStretchProp or
            ImGuiTableFlags.ScrollY
        if (!ImGui.beginTable("##play_changes", COLUMNS, flags, 0f, -DialogFooter.height())) return
        ImGui.tableSetupScrollFreeze(0, 1)
        listOf("object", "component", "field", "edit", "play").forEach {
            ImGui.tableSetupColumn(strings.getString("play_changes.col.$it"))
        }
        ImGui.tableSetupColumn("", ImGuiTableColumnFlags.WidthFixed)
        ImGui.tableHeadersRow()
        rows.forEachIndexed { index, change -> row(index, change) }
        ImGui.endTable()
    }

    private fun row(index: Int, change: PlayChange) {
        ImGui.pushID(index)
        ImGui.tableNextRow()
        cell(change.entity)
        cell(change.componentType)
        cell(change.label)
        // A script parameter missing from the scene runs with the default its script declares.
        val unset = change.key != null && change.editValue == null
        cell(if (unset) strings.getString("play_changes.value.default") else PlayChangeFormat.text(change.editValue))
        cell(PlayChangeFormat.text(change.playValue))
        ImGui.tableNextColumn()
        // UI scripts press a row's buttons as `window.play_changes/<object>/<component>/<field>/play_changes.keep`.
        UiProbe.scope(change.entity) {
            UiProbe.scope(change.componentType) {
                UiProbe.scope(change.label) {
                    if (keyButton("play_changes.keep")) keep(listOfNotNull(review.take(change)))
                    ImGui.sameLine()
                    if (keyButton("play_changes.discard")) review.take(change)
                }
            }
        }
        ImGui.popID()
    }

    private fun keyButton(key: String): Boolean = strings.tipped(ImGui.smallButton(strings.label(key)), key)

    private fun cell(text: String) {
        ImGui.tableNextColumn()
        ImGui.alignTextToFramePadding()
        ImGui.textUnformatted(text)
    }

    private fun keep(changes: List<PlayChange>) = engine.eventSystem.publish(PlayChangesAction.Keep(changes))

    override fun footerButtons(): List<FooterButton> = listOf(
        FooterButton("play_changes.discard_all", FooterButton.Role.CANCEL) { review.clear() },
        FooterButton("play_changes.keep_all", FooterButton.Role.PRIMARY) { keep(review.takeAll()) },
    )

    override fun onClosed() = review.clear()

    companion object {
        const val NAME = "window.play_changes"
        private const val COLUMNS = 6
    }
}
