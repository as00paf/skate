package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition

/** A new quest or objective, named after the first free `quest_N` / `objective_N`. */
internal object QuestDefaults {
    fun quest(existing: List<QuestDefinition>): QuestDefinition {
        val id = unique("quest", existing.map { it.id }.toSet())
        return QuestDefinition(id, "quest.$id.title", "quest.$id.description")
    }

    fun objective(quest: QuestDefinition): ObjectiveDefinition {
        val id = unique("objective", quest.objectives.map { it.id }.toSet())
        return ObjectiveDefinition(id, "quest.${quest.id}.$id")
    }

    private fun unique(prefix: String, taken: Set<String>) =
        generateSequence(1) { it + 1 }.map { "${prefix}_$it" }.first { it !in taken }
}
