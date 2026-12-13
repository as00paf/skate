package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu

/**
 * Shows or hides one built-in pause menu row ([PauseMenu.HIDEABLE_ENTRIES]) by editing the project's
 * `game.settings.json` ([com.pafoid.skate.engine.ui.GameSettings.hiddenEntries]); editor Play and the export read it.
 */
class SetPauseMenuEntryShownCommand(
    private val store: GameSettingsStore,
    private val entry: String,
    private val shown: Boolean,
) : Command {
    private val before = store.settings.hiddenEntries

    val isNoOp: Boolean get() = entry !in PauseMenu.HIDEABLE_ENTRIES || (entry !in before) == shown

    override fun execute() = store.update { it.copy(hiddenEntries = if (shown) it.hiddenEntries - entry else it.hiddenEntries + entry) }

    override fun undo() = store.update { it.copy(hiddenEntries = before) }

    override fun getDisplayName(): String = if (shown) "Show Pause Menu Row" else "Hide Pause Menu Row"
    override fun getTargetName(): String = entry
}
