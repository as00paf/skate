package com.pafoid.skate.engine.gameplay.quests

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ObjectiveDefinition(
    val id: String,
    val descriptionKey: String,
    val goal: Int = 1,
    /** A counter name: [QuestService.addStat] on it feeds this objective's progress. */
    val stat: String? = null,
    val optional: Boolean = false,
    val hidden: Boolean = false,
)

/** Something a finished quest gives; game code applies it from the [QuestCompleted] event. */
@Serializable
data class QuestReward(val kind: String, val id: String = "", val amount: Int = 1)

@Serializable
data class QuestDefinition(
    val id: String,
    val titleKey: String,
    val descriptionKey: String,
    val objectives: List<ObjectiveDefinition> = emptyList(),
    /** Objectives accept progress one after another, in list order. */
    val ordered: Boolean = true,
    /** Quests that must be completed before this one becomes available. */
    val requires: List<String> = emptyList(),
    val autoStart: Boolean = false,
    val hidden: Boolean = false,
    val rewards: List<QuestReward> = emptyList(),
)

/** The `.quests` asset: one per game. */
@Serializable
data class QuestSet(val quests: List<QuestDefinition> = emptyList()) {
    fun validate(): List<String> {
        val problems = mutableListOf<String>()
        val ids = quests.map { it.id }.toSet()
        val seen = HashSet<String>()
        for (quest in quests) {
            if (quest.id.isBlank()) {
                problems += "A quest has a blank id"
            } else if (!seen.add(quest.id)) {
                problems += "Quest '${quest.id}' is defined twice"
            }
            val objectiveIds = HashSet<String>()
            for (objective in quest.objectives) {
                if (objective.id.isBlank() || !objectiveIds.add(objective.id)) {
                    problems += "Quest '${quest.id}' has a blank or repeated objective id '${objective.id}'"
                }
                if (objective.goal < 1) {
                    problems += "Objective '${quest.id}/${objective.id}' has goal ${objective.goal}, below 1"
                }
            }
            quest.requires.filter { it !in ids }.forEach {
                problems += "Quest '${quest.id}' requires unknown quest '$it'"
            }
        }
        if (problems.isEmpty() && hasRequirementCycle()) problems += "Quest requirements form a cycle"
        return problems
    }

    private fun hasRequirementCycle(): Boolean {
        val byId = quests.associateBy { it.id }
        val done = HashSet<String>()
        val path = HashSet<String>()
        fun visit(id: String): Boolean {
            val cyclic = id in path || (id !in done && path.add(id) && byId.getValue(id).requires.any { visit(it) })
            path.remove(id)
            done.add(id)
            return cyclic
        }
        return quests.any { visit(it.id) }
    }

    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        const val EXTENSION = "quests"

        /** Where a game keeps it: `Assets/Data/<FILE_NAME>`. */
        const val FILE_NAME = "game.$EXTENSION"

        private val JSON = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

        fun decode(text: String): QuestSet = JSON.decodeFromString(serializer(), text)
    }
}
