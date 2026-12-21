package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.events.AchievementAction
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.PlatformSettings
import com.pafoid.skate.engine.platform.SteamAchievement
import com.pafoid.skate.engine.platform.SteamSettings
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiTableFlags

/**
 * The project's achievements (defined in Project Settings > Steam) with their state on the current platform
 * services. Unlock and Reset are one undo step each; AchievementActionHandler does the work.
 */
class AchievementsWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val settings: () -> SteamSettings = { PlatformSettings.steam },
) : EditorWindow(NAME) {
    private val strings = engine.stringManager

    override val icon: String = Icons.STAR
    override val relatedWindows: List<String> = listOf("window.console")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings, engine.eventSystem) else content()
        }
        ImGui.end()
    }

    private fun content() {
        val services = Platform.services
        val achievements = settings().achievements
        val key = if (services.isPlatformAvailable) "achievements.platform.steam" else "achievements.platform.local"
        ImGui.textWrapped(strings.getString(key))
        if (achievements.isEmpty()) {
            ImGui.textDisabled(strings.getString("achievements.empty"))
            return
        }
        val unlocked = achievements.count { services.achievements.isUnlocked(it.id) }
        ImGui.textDisabled(strings.getString("achievements.summary", unlocked, achievements.size))
        if (strings.tipped(ImGui.button(strings.label("achievements.reset_all")), "achievements.reset_all")) {
            engine.eventSystem.publish(AchievementAction.Reset(null))
        }
        if (ImGui.beginTable("##achievements", 3, TABLE_FLAGS)) {
            achievements.forEach { row(it, services.achievements.isUnlocked(it.id)) }
            ImGui.endTable()
        }
    }

    private fun row(achievement: SteamAchievement, unlocked: Boolean) {
        ImGui.tableNextRow()
        ImGui.tableNextColumn()
        ImGui.text(achievement.id)
        if (achievement.note.isNotBlank()) ImGui.textDisabled(achievement.note)
        ImGui.tableNextColumn()
        ImGui.text(strings.getString(if (unlocked) "achievements.state.unlocked" else "achievements.state.locked"))
        ImGui.tableNextColumn()
        if (unlocked) {
            val clicked = ImGui.button("${Icons.UNDO}##reset_${achievement.id}")
            if (strings.tippedWith(clicked, "achievements.reset.tooltip")) {
                engine.eventSystem.publish(AchievementAction.Reset(achievement.id))
            }
        } else {
            val clicked = ImGui.button("${Icons.STAR}##unlock_${achievement.id}")
            if (strings.tippedWith(clicked, "achievements.unlock.tooltip")) {
                engine.eventSystem.publish(AchievementAction.Unlock(achievement.id))
            }
        }
    }

    companion object {
        const val NAME = "window.achievements"
        private const val TABLE_FLAGS = ImGuiTableFlags.RowBg or ImGuiTableFlags.Borders or ImGuiTableFlags.Resizable
        private const val FIRST_WIDTH = 460f
        private const val FIRST_HEIGHT = 320f
    }
}
