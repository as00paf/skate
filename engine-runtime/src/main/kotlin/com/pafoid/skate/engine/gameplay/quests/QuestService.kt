package com.pafoid.skate.engine.gameplay.quests

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.events.GameplayEvent
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

enum class QuestState { LOCKED, AVAILABLE, ACTIVE, COMPLETED, FAILED }

data class QuestStarted(val quest: QuestDefinition) : GameplayEvent("quest.started")

data class QuestObjectiveProgressed(val quest: String, val objective: String, val value: Int, val goal: Int) :
    GameplayEvent("quest.objective.progressed")

data class QuestObjectiveCompleted(val quest: String, val objective: String) :
    GameplayEvent("quest.objective.completed")

/** Published once per quest completion; [QuestDefinition.rewards] are applied from it. */
data class QuestCompleted(val quest: QuestDefinition) : GameplayEvent("quest.completed")

data class QuestFailed(val quest: QuestDefinition) : GameplayEvent("quest.failed")

/**
 * State and objective progress for one game's [QuestSet]. Kept per save slot in the `quests` section. LOCKED and
 * AVAILABLE are derived from the requirements, only ACTIVE, COMPLETED and FAILED are stored. Unknown ids are warned
 * about once and ignored. One class for the state machine and its save codec: splitting it would only spread the shared
 * maps.
 */
@Suppress("TooManyFunctions")
class QuestService(
    private val publish: (Event) -> Unit = {},
    private val warn: (String) -> Unit = {},
) : SaveParticipant {
    private var definitions: Map<String, QuestDefinition> = emptyMap()
    private val states = LinkedHashMap<String, QuestState>()
    private val progress = HashMap<String, Int>()
    private val stats = HashMap<String, Int>()
    private val warned = HashSet<String>()

    val all: List<QuestDefinition> get() = definitions.values.toList()

    fun define(set: QuestSet) {
        val problems = set.validate()
        if (problems.isNotEmpty()) warn("Quests ignored: ${problems.joinToString("; ")}")
        definitions = if (problems.isEmpty()) set.quests.associateBy { it.id } else emptyMap()
        states.keys.retainAll(definitions.keys)
        progress.keys.retainAll { it.substringBefore(SEPARATOR) in definitions }
        warned.clear()
        startAutomatic()
    }

    fun state(id: String): QuestState {
        val quest = definitions[id] ?: return QuestState.LOCKED
        return states[id] ?: if (quest.requires.all { states[it] == QuestState.COMPLETED }) {
            QuestState.AVAILABLE
        } else {
            QuestState.LOCKED
        }
    }

    fun progress(quest: String, objective: String): Int = progress[key(quest, objective)] ?: 0

    /** Empty for an unknown quest, which is warned about once. */
    fun rewards(id: String): List<QuestReward> = known(id)?.rewards.orEmpty()

    fun isObjectiveDone(quest: String, objective: String): Boolean {
        val goal = objectiveOf(quest, objective)?.goal ?: return false
        return progress(quest, objective) >= goal
    }

    fun activeQuests(): List<QuestDefinition> = all.filter { state(it.id) == QuestState.ACTIVE }

    fun start(id: String) {
        val quest = known(id) ?: return
        if (state(id) != QuestState.AVAILABLE) return
        states[id] = QuestState.ACTIVE
        publish(QuestStarted(quest))
        if (quest.objectives.none { !it.optional }) complete(quest) else applyStats(quest)
    }

    fun fail(id: String) {
        val quest = known(id) ?: return
        if (states[id] != QuestState.ACTIVE) return
        states[id] = QuestState.FAILED
        publish(QuestFailed(quest))
    }

    /** Puts an active or failed quest back to available with no progress. */
    fun abandon(id: String) {
        known(id) ?: return
        if (states[id] == QuestState.COMPLETED) return
        clear(id)
    }

    fun report(quest: String, objective: String, amount: Int = 1) =
        change(quest, objective) { progress(quest, objective) + amount.coerceAtLeast(0) }

    fun complete(quest: String, objective: String) = change(quest, objective) { it.goal }

    /** Adds to the counter [stat], and so to every active objective fed by it. */
    fun addStat(stat: String, amount: Int = 1) {
        stats[stat] = (stats[stat] ?: 0) + amount
        val total = stats.getValue(stat)
        for (quest in activeQuests()) {
            quest.objectives.filter { it.stat == stat }.forEach { change(quest.id, it.id) { _ -> total } }
        }
    }

    fun reset(id: String? = null) {
        if (id == null) {
            states.clear()
            progress.clear()
            stats.clear()
        } else {
            clear(id)
        }
    }

    private fun clear(id: String) {
        states.remove(id)
        progress.keys.removeAll { it.substringBefore(SEPARATOR) == id }
    }

    private fun applyStats(quest: QuestDefinition) {
        for (objective in quest.objectives) {
            val total = objective.stat?.let { stats[it] } ?: continue
            change(quest.id, objective.id) { total }
        }
    }

    private fun change(questId: String, objectiveId: String, newValue: (ObjectiveDefinition) -> Int) {
        val quest = known(questId) ?: return
        val objective = objectiveOf(questId, objectiveId)
        if (objective == null) {
            if (warned.add(key(questId, objectiveId))) warn("Unknown objective '$questId/$objectiveId'")
        } else if (states[questId] == QuestState.ACTIVE && acceptsProgress(quest, objective)) {
            val value = newValue(objective).coerceIn(0, objective.goal)
            if (value != progress(questId, objectiveId)) advance(quest, objective, value)
        }
    }

    private fun advance(quest: QuestDefinition, objective: ObjectiveDefinition, value: Int) {
        progress[key(quest.id, objective.id)] = value
        publish(QuestObjectiveProgressed(quest.id, objective.id, value, objective.goal))
        if (value < objective.goal) return
        publish(QuestObjectiveCompleted(quest.id, objective.id))
        if (quest.ordered) applyStats(quest)
        if (quest.objectives.all { it.optional || isObjectiveDone(quest.id, it.id) }) complete(quest)
    }

    private fun acceptsProgress(quest: QuestDefinition, objective: ObjectiveDefinition): Boolean {
        if (!quest.ordered) return true
        val current = quest.objectives.firstOrNull { !it.optional && !isObjectiveDone(quest.id, it.id) }
        return current == null || quest.objectives.indexOf(objective) <= quest.objectives.indexOf(current)
    }

    private fun complete(quest: QuestDefinition) {
        states[quest.id] = QuestState.COMPLETED
        publish(QuestCompleted(quest))
        startAutomatic()
    }

    private fun startAutomatic() {
        var started = true
        while (started) {
            started = false
            for (quest in definitions.values) {
                if (quest.autoStart && state(quest.id) == QuestState.AVAILABLE) {
                    start(quest.id)
                    started = true
                }
            }
        }
    }

    private fun known(id: String): QuestDefinition? {
        val quest = definitions[id]
        if (quest == null && warned.add(id)) warn("Unknown quest '$id'")
        return quest
    }

    private fun objectiveOf(quest: String, objective: String) =
        definitions[quest]?.objectives?.firstOrNull { it.id == objective }

    private fun key(quest: String, objective: String) = "$quest$SEPARATOR$objective"

    override fun write(save: SaveGame) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(states.size)
            for ((id, state) in states) {
                out.writeUTF(id)
                out.writeUTF(state.name)
            }
            out.writeInt(progress.size)
            for ((id, value) in progress) {
                out.writeUTF(id)
                out.writeInt(value)
            }
            out.writeInt(stats.size)
            for ((name, value) in stats) {
                out.writeUTF(name)
                out.writeInt(value)
            }
        }
        save.put(SECTION, bytes.toByteArray())
    }

    /** A save without the section, or an unreadable one, loads as no progress. Ids no longer defined are dropped. */
    override fun read(save: SaveGame) {
        reset()
        val bytes = save[SECTION] ?: return startAutomatic()
        try {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                repeat(input.readInt()) {
                    val id = input.readUTF()
                    val state = QuestState.valueOf(input.readUTF())
                    if (id in definitions) states[id] = state
                }
                repeat(input.readInt()) {
                    val id = input.readUTF()
                    val value = input.readInt()
                    val quest = id.substringBefore(SEPARATOR)
                    if (objectiveOf(quest, id.substringAfter(SEPARATOR)) != null) progress[id] = value
                }
                repeat(input.readInt()) { stats[input.readUTF()] = input.readInt() }
            }
        } catch (e: IOException) {
            reset()
            warn("The save's quests are unreadable and were not loaded: ${e.message}")
        } catch (e: IllegalArgumentException) {
            reset()
            warn("The save's quests are unreadable and were not loaded: ${e.message}")
        }
        startAutomatic()
    }

    companion object {
        val SECTION = SaveSections.game("quests")
        private const val SEPARATOR = '/'
    }
}
