package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.QuestOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.quests.QuestState
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.type.ImInt
import imgui.type.ImString
import kotlinx.serialization.json.Json

/**
 * The game's quests (`Assets/Data/game.quests`): add, reorder and edit quests and their objectives, and start,
 * complete, fail or reset them for a debug run. Every edit is one undo step (`quests.*` operations).
 */
class QuestsWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val quests: () -> QuestService,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val texts = HashMap<String, ImString>()
    private val numbers = HashMap<String, ImInt>()

    override val icon: String = Icons.STAR
    override val relatedWindows: List<String> = listOf("window.console", "window.achievements")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings, engine.eventSystem) else content(quests())
        }
        ImGui.end()
    }

    private fun content(service: QuestService) {
        val definitions = service.all
        if (strings.tipped(ImGui.button(strings.label("quests.add")), "quests.add")) {
            define(QuestSet(definitions + QuestDefaults.quest(definitions)))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("quests.reset_all")), "quests.reset_all")) {
            EditorViews.run(QuestOps.reset, null)
        }
        if (definitions.isEmpty()) {
            ImGui.textDisabled(strings.getString("quests.empty"))
            return
        }
        val done = definitions.count { service.state(it.id) == QuestState.COMPLETED }
        ImGui.textDisabled(strings.getString("quests.summary", done, definitions.size))
        definitions.forEachIndexed { index, quest ->
            if (ImGui.collapsingHeader("${quest.id}###quest_${quest.id}")) {
                ImGui.pushID(quest.id)
                questBody(service, definitions, index, quest)
                ImGui.popID()
            }
        }
    }

    private fun questBody(service: QuestService, all: List<QuestDefinition>, index: Int, quest: QuestDefinition) {
        fun update(change: QuestDefinition) = define(QuestSet(all.toMutableList().also { it[index] = change }))
        ImGui.text(strings.getString("quests.state.${service.state(quest.id).name.lowercase()}"))
        debugButtons(service, quest)
        field("quests.field.title_key", "title", quest.titleKey) { update(quest.copy(titleKey = it)) }
        field("quests.field.description_key", "description", quest.descriptionKey) {
            update(quest.copy(descriptionKey = it))
        }
        field("quests.field.requires", "requires", quest.requires.joinToString(", ")) { value ->
            update(quest.copy(requires = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }))
        }
        flag("quests.field.ordered", quest.ordered) { update(quest.copy(ordered = it)) }
        ImGui.sameLine()
        flag("quests.field.auto_start", quest.autoStart) { update(quest.copy(autoStart = it)) }
        ImGui.sameLine()
        flag("quests.field.hidden", quest.hidden) { update(quest.copy(hidden = it)) }
        quest.objectives.forEachIndexed { i, objective ->
            ImGui.pushID(objective.id)
            objectiveRow(service, quest, objective) { change ->
                update(quest.copy(objectives = quest.objectives.toMutableList().also {
                    if (change == null) it.removeAt(i) else it[i] = change
                }))
            }
            ImGui.popID()
        }
        if (strings.tipped(ImGui.button(strings.label("quests.objective.add")), "quests.objective.add")) {
            update(quest.copy(objectives = quest.objectives + QuestDefaults.objective(quest)))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("quests.move_up")), "quests.move_up") && index > 0) {
            define(QuestSet(all.toMutableList().also { it.add(index - 1, it.removeAt(index)) }))
        }
        ImGui.sameLine()
        val down = strings.tipped(ImGui.button(strings.label("quests.move_down")), "quests.move_down")
        if (down && index < all.lastIndex) {
            define(QuestSet(all.toMutableList().also { it.add(index + 1, it.removeAt(index)) }))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("quests.remove")), "quests.remove")) {
            val rest = all.filterIndexed { i, _ -> i != index }
            define(QuestSet(rest.map { it.copy(requires = it.requires - quest.id) }))
        }
    }

    private fun debugButtons(service: QuestService, quest: QuestDefinition) {
        val state = service.state(quest.id)
        if (state == QuestState.AVAILABLE &&
            strings.tipped(ImGui.button(strings.label("quests.start")), "quests.start")
        ) {
            EditorViews.run(QuestOps.start, quest.id)
        }
        if (state == QuestState.ACTIVE) {
            if (strings.tipped(ImGui.button(strings.label("quests.fail")), "quests.fail")) {
                EditorViews.run(QuestOps.fail, quest.id)
            }
        }
        if (state != QuestState.AVAILABLE && state != QuestState.LOCKED) {
            ImGui.sameLine()
            if (strings.tipped(ImGui.button(strings.label("quests.reset")), "quests.reset")) {
                EditorViews.run(QuestOps.reset, quest.id)
            }
        }
    }

    private fun objectiveRow(
        service: QuestService,
        quest: QuestDefinition,
        objective: ObjectiveDefinition,
        update: (ObjectiveDefinition?) -> Unit,
    ) {
        ImGui.separator()
        val progress = service.progress(quest.id, objective.id)
        ImGui.text(strings.getString("quests.objective.progress", objective.id, progress, objective.goal))
        field("quests.field.objective_description_key", "o_description", objective.descriptionKey) {
            update(objective.copy(descriptionKey = it))
        }
        field("quests.field.objective_stat", "o_stat", objective.stat.orEmpty()) {
            update(objective.copy(stat = it.trim().ifEmpty { null }))
        }
        number("quests.field.objective_goal", "o_goal", objective.goal) {
            update(objective.copy(goal = it.coerceAtLeast(1)))
        }
        flag("quests.field.optional", objective.optional) { update(objective.copy(optional = it)) }
        ImGui.sameLine()
        flag("quests.field.hidden", objective.hidden) { update(objective.copy(hidden = it)) }
        if (service.state(quest.id) == QuestState.ACTIVE && !service.isObjectiveDone(quest.id, objective.id) &&
            strings.tipped(ImGui.button(strings.label("quests.objective.complete")), "quests.objective.complete")
        ) {
            EditorViews.run(QuestOps.complete, QuestOps.ObjectiveArgs(quest.id, objective.id))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("quests.objective.remove")), "quests.objective.remove")) {
            update(null)
        }
    }

    private fun field(labelKey: String, field: String, value: String, commit: (String) -> Unit) {
        val buffer = texts.getOrPut(bufferKey(field)) { ImString(value, TEXT_LIMIT) }
        ImGui.inputText(strings.label(labelKey), buffer)
        if (ImGui.isItemDeactivatedAfterEdit()) commit(buffer.get()) else if (!ImGui.isItemActive()) buffer.set(value)
    }

    private fun number(labelKey: String, field: String, value: Int, commit: (Int) -> Unit) {
        val buffer = numbers.getOrPut(bufferKey(field)) { ImInt(value) }
        ImGui.inputInt(strings.label(labelKey), buffer)
        if (ImGui.isItemDeactivatedAfterEdit()) commit(buffer.get()) else if (!ImGui.isItemActive()) buffer.set(value)
    }

    private fun flag(labelKey: String, value: Boolean, commit: (Boolean) -> Unit) {
        if (ImGui.checkbox(strings.label(labelKey), value)) commit(!value)
    }

    private fun bufferKey(field: String) = ImGui.getID(field).toString()

    /** Saves [set] through `quests.define`, one undo step. */
    internal fun define(set: QuestSet) =
        EditorViews.run(QuestOps.define, Json.encodeToJsonElement(QuestSet.serializer(), set))

    companion object {
        const val NAME = "window.quests"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 420f
        private const val TEXT_LIMIT = 256
    }
}
