package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestState
import com.pafoid.skate.engine.scripting.api.ScriptQuestEvents
import com.pafoid.skate.engine.scripting.api.ScriptQuestReward
import com.pafoid.skate.engine.scripting.api.ScriptQuestStates
import com.pafoid.skate.engine.scripting.api.ScriptQuests

/** [ScriptQuests] over the engine's [QuestService]; [on] registers an event handler owned by the script. */
class GameScriptQuests(
    private val service: QuestService,
    private val on: (String, (Any?) -> Unit) -> Unit,
) : ScriptQuests {
    override fun start(id: String) = service.start(id)

    override fun report(quest: String, objective: String, amount: Int) = service.report(quest, objective, amount)

    override fun complete(quest: String, objective: String) = service.complete(quest, objective)

    override fun fail(id: String) = service.fail(id)

    override fun state(id: String): String = when (service.state(id)) {
        QuestState.LOCKED -> ScriptQuestStates.LOCKED
        QuestState.AVAILABLE -> ScriptQuestStates.AVAILABLE
        QuestState.ACTIVE -> ScriptQuestStates.ACTIVE
        QuestState.COMPLETED -> ScriptQuestStates.COMPLETED
        QuestState.FAILED -> ScriptQuestStates.FAILED
    }

    override fun progress(quest: String, objective: String): Int = service.progress(quest, objective)

    override fun rewards(id: String): List<ScriptQuestReward> =
        service.rewards(id).map { ScriptQuestReward(it.kind, it.id, it.amount) }

    override fun onCompleted(handler: (id: String) -> Unit) =
        on(ScriptQuestEvents.COMPLETED) { payload -> handler(payload.toString()) }
}
