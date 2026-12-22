package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.operations.AchievementOps
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.changed
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.PlatformSettings
import com.pafoid.skate.engine.platform.SteamAchievement
import com.pafoid.skate.engine.platform.SteamSettings
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiTableFlags

/**
 * The project's achievements (defined in Project Settings > Steam) with their state on the current platform
 * services. Unlock and Reset are one undo step each (`achievements.*` operations).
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
            reset(null)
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
                reset(achievement.id)
            }
        } else {
            val clicked = ImGui.button("${Icons.STAR}##unlock_${achievement.id}")
            if (strings.tippedWith(clicked, "achievements.unlock.tooltip")) {
                unlock(achievement.id)
            }
        }
    }

    /** Unlocks [id] through `achievements.unlock` (one undo step) and logs it. */
    internal fun unlock(id: String) = run(AchievementOps.unlock, id, "achievements.log.unlocked", id)

    /** Resets [id], or every achievement when null, through `achievements.reset`, and logs it. */
    internal fun reset(id: String?) {
        val key = if (id == null) "achievements.log.reset_all" else "achievements.log.reset"
        run(AchievementOps.reset, id, key, id.orEmpty())
    }

    private fun <A> run(op: Operation<A>, args: A, key: String, name: String) {
        val result = EditorViews.run(op, args) ?: return
        if (result.changed) engine.logger.logEditor(strings.getString(key, name), LogLevel.INFO)
    }

    companion object {
        const val NAME = "window.achievements"
        private const val TABLE_FLAGS = ImGuiTableFlags.RowBg or ImGuiTableFlags.Borders or ImGuiTableFlags.Resizable
        private const val FIRST_WIDTH = 460f
        private const val FIRST_HEIGHT = 320f
    }
}
