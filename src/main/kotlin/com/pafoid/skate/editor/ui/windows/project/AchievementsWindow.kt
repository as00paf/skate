package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.AchievementOps
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.changed
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.platform.Platform
import imgui.ImGui
import imgui.flag.ImGuiCond
import kotlinx.serialization.json.Json

class AchievementsWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val achievements: () -> AchievementService,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val fields = DefinitionFields(strings, "achievements")
    private val form = AchievementForm(strings, engine.gameStrings, fields)

    override val icon: String = Icons.TROPHY
    override val relatedWindows: List<String> = listOf("window.quests", "window.project_settings", "window.console")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings) else loaded()
        }
        ImGui.end()
    }

    private fun loaded() {
        val service = try {
            achievements()
        } catch (e: OpFailure) {
            MImGui.wrappedText(e.message.orEmpty())
            return
        }
        content(service)
    }

    private fun content(service: AchievementService) {
        val definitions = service.all
        fields.refusals.showFailure("achievements")
        if (button("achievements.add")) define(definitions + AchievementDefaults.achievement(definitions))
        if (definitions.isEmpty()) {
            MImGui.wrappedText(strings.getString("achievements.empty"))
            return
        }
        ImGui.sameLine()
        if (button("achievements.reset_all")) reset(null)
        val unlocked = definitions.count { service.isUnlocked(it.id) }
        ImGui.textDisabled(strings.getString("achievements.summary", unlocked, definitions.size))
        if (Platform.services.isPlatformAvailable) {
            MImGui.wrappedText(strings.getString("achievements.platform.steam"))
        }
        definitions.forEachIndexed { index, definition ->
            val key = "achievement_$index"
            if (MImGui.collapsingHeader(key, "${headerText(definition)}###$key")) {
                ImGui.pushID(index)
                state(service, definition)
                form.draw(definitions, index, ::define)
                ImGui.popID()
            }
        }
    }

    private fun headerText(definition: AchievementDefinition): String {
        val title = definition.titleKey.takeIf(engine.gameStrings::hasString) ?: return definition.id
        return "${engine.gameStrings.getString(title)} (${definition.id})"
    }

    private fun state(service: AchievementService, definition: AchievementDefinition) {
        val progress = service.progress(definition.id)
        val unlocked = service.isUnlocked(definition.id)
        val key = if (unlocked) "achievements.state.unlocked" else "achievements.state.locked"
        ImGui.alignTextToFramePadding()
        ImGui.text(strings.getString(key, progress, definition.goal))
        val unlockedOnSteam = definition.steamName?.let(Platform.services.achievements::isUnlocked) == true
        if (!unlocked) {
            ImGui.sameLine()
            if (button("achievements.unlock")) unlock(definition.id)
        }
        if (unlocked || progress > 0 || unlockedOnSteam) {
            ImGui.sameLine()
            if (button("achievements.reset")) reset(definition.id)
        }
    }

    private fun button(key: String): Boolean = strings.tipped(ImGui.button(strings.label(key)), key)

    private fun define(definitions: List<AchievementDefinition>) {
        val set = Json.encodeToJsonElement(AchievementSet.serializer(), AchievementSet(definitions))
        fields.refusals.submit(AchievementOps.define, set)
    }

    private fun unlock(id: String) = run(AchievementOps.unlock, id, "achievements.log.unlocked", id)

    private fun reset(id: String?) {
        val key = if (id == null) "achievements.log.reset_all" else "achievements.log.reset"
        run(AchievementOps.reset, id, key, id.orEmpty())
    }

    private fun <A> run(op: Operation<A>, args: A, key: String, name: String) {
        val result = EditorViews.run(op, args) ?: return
        if (result.changed) engine.logger.logEditor(strings.getString(key, name), LogLevel.INFO)
    }

    companion object {
        const val NAME = "window.achievements"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 420f
    }
}
