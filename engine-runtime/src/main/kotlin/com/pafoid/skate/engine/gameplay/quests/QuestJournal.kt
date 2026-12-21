package com.pafoid.skate.engine.gameplay.quests

data class ObjectiveEntry(
    val id: String,
    val descriptionKey: String,
    val value: Int,
    val goal: Int,
    val done: Boolean,
    val optional: Boolean,
)

data class QuestEntry(
    val id: String,
    val titleKey: String,
    val descriptionKey: String,
    val state: QuestState,
    val objectives: List<ObjectiveEntry>,
)

/**
 * What the journal and tracker widgets show, read from a [QuestService]: no widget code, so the runtime UI only
 * renders it. Hidden quests stay out until started, hidden objectives until done, and locked quests never show.
 */
class QuestJournal(private val quests: QuestService) {
    private var pinned: String? = null

    /** The quest the player pinned while it is still active, else the first active one. */
    val tracked: QuestEntry?
        get() {
            val active = quests.activeQuests()
            val quest = active.firstOrNull { it.id == pinned } ?: active.firstOrNull()
            return quest?.let(::entry)
        }

    fun track(id: String?) {
        pinned = id
    }

    fun entries(vararg states: QuestState): List<QuestEntry> {
        val wanted = if (states.isEmpty()) DEFAULT_STATES else states.toSet()
        return quests.all
            .filter { quest ->
                val state = quests.state(quest.id)
                state in wanted && (!quest.hidden || state != QuestState.AVAILABLE)
            }
            .map(::entry)
    }

    private fun entry(quest: QuestDefinition): QuestEntry {
        val objectives = quest.objectives
            .filter { !it.hidden || quests.isObjectiveDone(quest.id, it.id) }
            .map {
                ObjectiveEntry(
                    it.id,
                    it.descriptionKey,
                    quests.progress(quest.id, it.id),
                    it.goal,
                    quests.isObjectiveDone(quest.id, it.id),
                    it.optional,
                )
            }
        return QuestEntry(quest.id, quest.titleKey, quest.descriptionKey, quests.state(quest.id), objectives)
    }

    private companion object {
        val DEFAULT_STATES = setOf(QuestState.AVAILABLE, QuestState.ACTIVE, QuestState.COMPLETED, QuestState.FAILED)
    }
}
