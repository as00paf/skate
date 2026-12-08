package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ui.GameOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.GameSettingsStore
import imgui.ImGui

/**
 * Project Settings › Game › Pause menu options (GUI-24): one checkbox per registered [GameOption]; unticked options are
 * left out of the pause menu, in editor Play and in the exported game. Each click is saved at once in the project's
 * `game.settings.json` ([com.pafoid.skate.engine.ui.GameSettings.hiddenOptions]).
 *
 * @param gameStrings the game's runtime strings, for the option labels the pause menu shows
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
        val all = options.all
        if (all.isEmpty()) {
            MImGui.textDisabled(strings.getString("settings.project.game.pause_options.none"))
            return
        }
        all.forEach { option ->
            val shown = option.id !in settings.settings.hiddenOptions
            if (MImGui.checkbox(label(option), shown, option.id)) setShown(settings, option.id, !shown)
            Tooltips.show(strings, "settings.project.game.pause_options.option.tooltip")
        }
    }

    /** The pause menu's label for [option] at its default value, e.g. "Frame rate: Project". */
    private fun label(option: GameOption): String = gameStrings.getString(option.labelKey(option.default))

    companion object {
        /** Shows option [id] in the pause menu ([shown] true) or hides it, and saves [store]. */
        fun setShown(store: GameSettingsStore, id: String, shown: Boolean) = store.update { it.withOptionShown(id, shown) }
    }
}
