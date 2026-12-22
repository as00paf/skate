package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.operations.ProjectSettingsOps.PauseEntry
import com.pafoid.skate.editor.operations.ProjectSettingsOps.PauseOption
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ui.GameOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import imgui.ImGui

/**
 * Project Settings › Game › Pause menu options: one checkbox per built-in row ([PauseMenu.HIDEABLE_ENTRIES]) and per
 * registered [GameOption], each through an undoable command (`project.setPauseMenuEntryShown` / `...OptionShown`); unticked ones are left out of the pause menu, in editor Play and in
 * the exported game.
 */
class PauseMenuOptionsPanel(
    private val strings: StringManager,
    private val gameStrings: StringManager,
    private val options: GameOptions,
    private val store: () -> GameSettingsStore?,
) {
    fun render() {
        val settings = store() ?: return
        MImGui.labeledSeparator(strings.getString("settings.project.game.pause_options"))
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("settings.project.game.pause_options.desc"))
        ImGui.popTextWrapPos()
        renderEntries(settings)
        val all = options.all
        if (all.isEmpty()) {
            MImGui.textDisabled(strings.getString("settings.project.game.pause_options.none"))
            return
        }
        all.forEach { option ->
            val shown = option.id !in settings.settings.hiddenOptions
            if (MImGui.checkboxWide(label(option), shown, option.id)) {
                edit(ProjectSettingsOps.setPauseMenuOptionShown, PauseOption(option.id, !shown))
            }
            Tooltips.show(strings, "settings.project.game.pause_options.option.tooltip")
        }
    }

    private fun renderEntries(settings: GameSettingsStore) {
        ENTRY_LABEL_KEYS.forEach { (entry, key) ->
            val shown = entry !in settings.settings.hiddenEntries
            if (MImGui.checkboxWide(strings.getString(key), shown, "entry.$entry")) {
                edit(ProjectSettingsOps.setPauseMenuEntryShown, PauseEntry(entry, !shown))
            }
            Tooltips.show(strings, "settings.project.game.pause_entries.tooltip")
        }
    }

    private fun label(option: GameOption): String = gameStrings.getString(option.labelKey(option.default))

    companion object {
        /** Label key of each hideable built-in row, in pause menu order. */
        val ENTRY_LABEL_KEYS: List<Pair<String, String>> = listOf(
            PauseMenu.REPLAY to "settings.project.game.pause_entries.replay",
            PauseMenu.RESTART to "settings.project.game.pause_entries.restart",
            PauseMenu.SAVE_ROW to "settings.project.game.pause_entries.save_load",
            PauseMenu.LANGUAGE to "settings.project.game.pause_entries.language",
            PauseMenu.DISPLAY to "settings.project.game.pause_entries.display",
            PauseMenu.VOLUME to "settings.project.game.pause_entries.volume",
        )
    }
}

private fun <A> edit(op: Operation<A>, args: A): OpResult? = EditorViews.project.edit(op, args)
