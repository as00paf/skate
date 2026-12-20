package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.quests.QuestSet

/** Quests window requests, run by QuestActionHandler. A null [quest] resets every quest. */
sealed class QuestAction(eventName: String) : Event(eventName) {
    data class Define(val set: QuestSet) : QuestAction("quests.define")

    data class Start(val quest: String) : QuestAction("quests.start")

    data class Complete(val quest: String, val objective: String) : QuestAction("quests.complete")

    data class Fail(val quest: String) : QuestAction("quests.fail")

    data class Reset(val quest: String?) : QuestAction("quests.reset")
}
