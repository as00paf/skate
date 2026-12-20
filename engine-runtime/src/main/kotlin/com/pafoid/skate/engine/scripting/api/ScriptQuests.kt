package com.pafoid.skate.engine.scripting.api

/**
 * `ctx.quests`: the game's quests, declared in its quests asset, with state and progress kept in every save slot.
 * Nothing here throws: an undeclared quest or objective is ignored and logged once in the console.
 */
interface ScriptQuests {
    /** Starts [id] when it is available. */
    fun start(id: String)

    /** Adds [amount] to the progress of [objective] of [quest]; reaching its goal completes it. */
    fun report(quest: String, objective: String, amount: Int = 1)

    /** Completes [objective] of [quest] at once. */
    fun complete(quest: String, objective: String)

    /** Fails [id]. */
    fun fail(id: String)

    /** The state of [id]: one of [ScriptQuestStates]. */
    fun state(id: String): String

    /** The progress of [objective] of [quest], from 0 to its goal. */
    fun progress(quest: String, objective: String): Int

    /** Calls [handler] with the id of each quest completed, before a script update. Removed with the script. */
    fun onCompleted(handler: (id: String) -> Unit)
}

object ScriptQuestStates {
    const val LOCKED = "locked"
    const val AVAILABLE = "available"
    const val ACTIVE = "active"
    const val COMPLETED = "completed"
    const val FAILED = "failed"
}

/** Engine event scripts receive through [ScriptEvents.on]; [ScriptQuests.onCompleted] is the typed form. */
object ScriptQuestEvents {
    /** A quest was completed; the payload is its id. */
    const val COMPLETED = "quests.completed"
}

/** No quests (tests, tools): every quest is locked. */
object NoScriptQuests : ScriptQuests {
    override fun start(id: String) = Unit
    override fun report(quest: String, objective: String, amount: Int) = Unit
    override fun complete(quest: String, objective: String) = Unit
    override fun fail(id: String) = Unit
    override fun state(id: String): String = ScriptQuestStates.LOCKED
    override fun progress(quest: String, objective: String): Int = 0
    override fun onCompleted(handler: (id: String) -> Unit) = Unit
}
