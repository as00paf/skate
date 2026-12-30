package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.operations.QuestOps
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestState
import imgui.ImGui

class QuestForm(private val strings: StringManager, private val fields: DefinitionFields) {
    private val rewards = QuestRewardRows(strings, fields)

    fun draw(service: QuestService, all: List<QuestDefinition>, index: Int, define: (List<QuestDefinition>) -> Unit) {
        val quest = all[index]
        fun update(change: QuestDefinition) = define(all.replaced(index, change))
        fields.id("id", quest.id, all.map { it.id } - quest.id) {
            fields.refusals.submit(QuestOps.rename, QuestOps.RenameArgs(quest.id, it))
        }
        fields.textKey("title_key", quest.titleKey) { update(quest.copy(titleKey = it)) }
        fields.textKey("description_key", quest.descriptionKey) { update(quest.copy(descriptionKey = it)) }
        requirements(quest, all.map { it.id } - quest.id, ::update)
        fields.flag("ordered", quest.ordered) { update(quest.copy(ordered = it)) }
        ImGui.sameLine()
        fields.flag("auto_start", quest.autoStart) { update(quest.copy(autoStart = it)) }
        ImGui.sameLine()
        fields.flag("hidden", quest.hidden) { update(quest.copy(hidden = it)) }
        objectives(service, quest, ::update)
        ImGui.pushID("rewards")
        rewards.draw(quest.rewards) { update(quest.copy(rewards = it)) }
        ImGui.popID()
        ImGui.separator()
        strings.moveButtons("quests", all, index, define)
        if (strings.button("quests.remove")) {
            define(all.replaced(index, null).map { it.copy(requires = it.requires - quest.id) })
        }
    }

    private fun requirements(quest: QuestDefinition, others: List<String>, update: (QuestDefinition) -> Unit) {
        fun ids(text: String) = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        fields.checkedText(
            "requires",
            quest.requires.joinToString(", "),
            { typed ->
                val unknown = ids(typed).firstOrNull { it !in others }
                unknown?.let { strings.getString("definitions.unknown.quest", it) }
            },
        ) { update(quest.copy(requires = ids(it))) }
    }

    private fun objectives(service: QuestService, quest: QuestDefinition, update: (QuestDefinition) -> Unit) {
        ImGui.separatorText(strings.getString("quests.section.objectives"))
        quest.objectives.forEachIndexed { i, objective ->
            ImGui.pushID(i)
            objective(service, quest, objective) {
                update(quest.copy(objectives = quest.objectives.replaced(i, it)))
            }
            ImGui.separator()
            ImGui.popID()
        }
        if (strings.button("quests.objective.add")) {
            update(quest.copy(objectives = quest.objectives + QuestDefaults.objective(quest)))
        }
    }

    private fun objective(
        service: QuestService,
        quest: QuestDefinition,
        objective: ObjectiveDefinition,
        update: (ObjectiveDefinition?) -> Unit,
    ) {
        val progress = service.progress(quest.id, objective.id)
        ImGui.text(strings.getString("quests.objective.progress", objective.id, progress, objective.goal))
        fields.id("objective_id", objective.id, quest.objectives.map { it.id } - objective.id) {
            fields.refusals.submit(QuestOps.rename, QuestOps.RenameArgs(quest.id, it, objective.id))
        }
        fields.textKey("objective_description_key", objective.descriptionKey) {
            update(objective.copy(descriptionKey = it))
        }
        fields.text("objective_stat", objective.stat.orEmpty()) { update(objective.copy(stat = it.ifEmpty { null })) }
        fields.whole("objective_goal", objective.goal, NumberText.from(1)) { update(objective.copy(goal = it)) }
        fields.flag("optional", objective.optional) { update(objective.copy(optional = it)) }
        ImGui.sameLine()
        fields.flag("hidden", objective.hidden) { update(objective.copy(hidden = it)) }
        if (service.state(quest.id) == QuestState.ACTIVE && !service.isObjectiveDone(quest.id, objective.id)) {
            if (strings.button("quests.objective.complete")) {
                fields.refusals.submit(QuestOps.complete, QuestOps.ObjectiveArgs(quest.id, objective.id))
            }
            ImGui.sameLine()
        }
        if (strings.button("quests.objective.remove")) update(null)
    }
}
