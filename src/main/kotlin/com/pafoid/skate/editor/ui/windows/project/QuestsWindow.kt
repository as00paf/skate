package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.operations.QuestOps
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.quests.QuestState
import imgui.ImGui
import imgui.flag.ImGuiCond
import kotlinx.serialization.json.Json

class QuestsWindow(
    engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val quests: () -> QuestService,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val fields = DefinitionFields(strings, engine.gameStrings, "quests")
    private val form = QuestForm(strings, fields)

    override val icon: String = Icons.SCROLL
    override val relatedWindows: List<String> = listOf("window.console", "window.achievements")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings) else loadedOrProblem(quests)?.let(::content)
        }
        ImGui.end()
    }

    private fun content(service: QuestService) {
        val definitions = service.all
        fields.refusals.showFailure("quests")
        if (strings.button("quests.add")) define(definitions + QuestDefaults.quest(definitions))
        ImGui.sameLine()
        if (strings.button("quests.reset_all")) fields.refusals.submit(QuestOps.reset, null)
        if (definitions.isEmpty()) {
            ImGui.textDisabled(strings.getString("quests.empty"))
            return
        }
        val done = definitions.count { service.state(it.id) == QuestState.COMPLETED }
        ImGui.textDisabled(strings.getString("quests.summary", done, definitions.size))
        definitions.forEachIndexed { index, quest ->
            val key = "quest_$index"
            if (MImGui.collapsingHeader(key, "${quest.id}###$key")) {
                ImGui.pushID(index)
                ImGui.text(strings.getString("quests.state.${service.state(quest.id).name.lowercase()}"))
                debugButtons(service, quest)
                form.draw(service, definitions, index, ::define)
                ImGui.popID()
            }
        }
    }

    private fun debugButtons(service: QuestService, quest: QuestDefinition) {
        val state = service.state(quest.id)
        if (state == QuestState.AVAILABLE && strings.button("quests.start")) {
            fields.refusals.submit(QuestOps.start, quest.id)
        }
        if (state == QuestState.ACTIVE) {
            if (strings.button("quests.fail")) fields.refusals.submit(QuestOps.fail, quest.id)
            ImGui.sameLine()
        }
        val resettable = state != QuestState.AVAILABLE && state != QuestState.LOCKED
        if (resettable && strings.button("quests.reset")) fields.refusals.submit(QuestOps.reset, quest.id)
    }

    private fun define(quests: List<QuestDefinition>) {
        fields.refusals.submit(QuestOps.define, Json.encodeToJsonElement(QuestSet.serializer(), QuestSet(quests)))
    }

    companion object {
        const val NAME = "window.quests"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 420f
    }
}
