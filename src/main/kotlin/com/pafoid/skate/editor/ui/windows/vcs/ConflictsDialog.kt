package com.pafoid.skate.editor.ui.windows.vcs

import com.pafoid.skate.editor.events.VcsAction
import com.pafoid.skate.editor.imgui.DialogFooter
import com.pafoid.skate.editor.imgui.EditorDialog
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.theme.ThemeColors
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.vcs.BranchButtonModel
import com.pafoid.skate.editor.vcs.DiffSlot
import com.pafoid.skate.editor.vcs.Resolution
import com.pafoid.skate.editor.vcs.VcsSession
import com.pafoid.skate.editor.vcs.VcsWindows
import com.pafoid.skate.engine.core.Engine
import imgui.ImGui
import imgui.flag.ImGuiWindowFlags

class ConflictsDialog(
    private val engine: Engine,
    private val session: VcsSession,
    private val modals: VcsModals,
) : EditorDialog(NAME, engine.stringManager, 820f, 520f) {

    companion object {
        const val NAME = "window.vcs_conflicts"
    }

    private val strings = engine.stringManager
    private val eventSystem = engine.eventSystem
    private val ticked = linkedSetOf<String>()
    private val diff = DiffSlot()
    private var focusedPath: String? = null

    override val icon = Icons.WARNING
    override val relatedWindows = listOf(VcsWindows.COMMIT, VcsWindows.LOG)

    override fun content() {
        val state = session.state
        val conflicts = state.conflicts
        ticked.retainAll(conflicts.toSet())
        if (focusedPath != null && focusedPath !in conflicts) {
            focusedPath = null
            diff.clear()
        }
        if (conflicts.isEmpty()) {
            EmptyState.render(
                strings, Icons.CHECK, "vcs.conflicts.none", "vcs.conflicts.none.hint",
                listOf(
                    EmptyState.Action("vcs.conflicts.open_commit", Icons.CHECK) {
                        EditorViews.windows.show(VcsWindows.COMMIT)
                    },
                ),
            )
            return
        }
        state.merging?.let { textColored(ThemeColors.warning, "${Icons.CODE_MERGE} " + strings.getString("vcs.conflicts.merging", it.theirs, BranchButtonModel.branchName(state))) }
        ImGui.textWrapped(strings.getString("vcs.conflicts.message", conflicts.size))
        resolveBar(state.busy)
        val bottom = DialogFooter.height()
        val width = ImGui.getContentRegionAvailX()
        ImGui.beginChild("vcs_conflict_files", width * 0.38f, -bottom, true)
        val all = conflicts.all { it in ticked }
        if (ImGui.checkbox(strings.getString("vcs.select_all", conflicts.size) + "##vcs_conflicts_all", all)) {
            if (all) ticked.clear() else ticked.addAll(conflicts)
        }
        ImGui.separator()
        conflicts.forEach { path ->
            if (ImGui.checkbox("##tick_$path", path in ticked)) if (!ticked.remove(path)) ticked += path
            ImGui.sameLine()
            textColored(ThemeColors.danger, Icons.WARNING)
            ImGui.sameLine()
            if (ImGui.selectable("$path##conflict_$path", focusedPath == path)) focus(path)
            fileMenu(path, state.busy)
        }
        ImGui.endChild()
        ImGui.sameLine()
        ImGui.beginChild("vcs_conflict_diff", 0f, -bottom, true, ImGuiWindowFlags.HorizontalScrollbar)
        val sides = strings.getString("vcs.conflicts.sides", BranchButtonModel.branchName(state))
        DiffView.render(strings, diff.diff.takeIf { focusedPath != null }, "vcs.conflicts.pick", sides)
        ImGui.endChild()
    }

    private fun focus(path: String) {
        focusedPath = path
        session.showConflictDiff(diff, path)
    }

    private fun resolveBar(busy: Boolean) {
        val targets = targets()
        ImGui.beginDisabled(targets.isEmpty() || busy)
        if (strings.tipped(ImGui.button(strings.label("vcs.resolve.mine", "${Icons.CHECK} ")), "vcs.resolve.mine")) resolve(targets, Resolution.MINE)
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("vcs.resolve.theirs", "${Icons.ARROW_LEFT} ")), "vcs.resolve.theirs")) resolve(targets, Resolution.THEIRS)
        ImGui.endDisabled()
        ImGui.sameLine()
        ImGui.textDisabled(strings.getString("vcs.selected_count", targets.size))
    }

    private fun fileMenu(path: String, busy: Boolean) {
        if (!ImGui.beginPopupContextItem("vcs_conflict_menu_$path")) return
        if (strings.tipped(ImGui.menuItem(strings.label("vcs.resolve.mine", "${Icons.CHECK} "), null, false, !busy), "vcs.resolve.mine")) {
            resolve(listOf(path), Resolution.MINE)
        }
        if (strings.tipped(ImGui.menuItem(strings.label("vcs.resolve.theirs", "${Icons.ARROW_LEFT} "), null, false, !busy), "vcs.resolve.theirs")) {
            resolve(listOf(path), Resolution.THEIRS)
        }
        ImGui.separator()
        if (strings.tipped(ImGui.menuItem(strings.label("vcs.menu.copy_path", "${Icons.COPY} ")), "vcs.menu.copy_path")) ImGui.setClipboardText(path)
        ImGui.endPopup()
    }

    private fun resolve(paths: List<String>, resolution: Resolution) {
        eventSystem.publish(VcsAction.Resolve(paths, resolution))
    }

    override fun footerButtons(): List<FooterButton> {
        val state = session.state
        if (state.merging == null) return super.footerButtons()
        return listOf(
            FooterButton("vcs.popup.abort_merge", FooterButton.Role.SECONDARY, enabled = !state.busy, closes = false) { modals.confirmAbortMerge() },
            FooterButton("btn.close", FooterButton.Role.CANCEL),
        )
    }

    private fun targets(): List<String> = ticked.toList().ifEmpty { listOfNotNull(focusedPath) }
}
