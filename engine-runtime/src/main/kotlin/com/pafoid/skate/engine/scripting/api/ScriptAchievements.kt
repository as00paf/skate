package com.pafoid.skate.engine.scripting.api

/**
 * `ctx.achievements`: the game's achievements, declared in its achievements asset, with progress kept in every save
 * slot. Nothing here throws: an undeclared id is ignored and logged once in the console. Unlocking twice does nothing.
 */
interface ScriptAchievements {
    /** Adds [amount] to the progress of [id]; reaching its goal unlocks it. */
    fun report(id: String, amount: Int = 1)

    /** Unlocks [id] at once. */
    fun unlock(id: String)

    /** The progress of [id], from 0 to its goal. */
    fun progress(id: String): Int

    /** The goal of [id], as declared in the achievements asset; 0 for an undeclared one. */
    fun goal(id: String): Int

    fun isUnlocked(id: String): Boolean

    /** Calls [handler] with the id of each achievement unlocked, before a script update. Removed with the script. */
    fun onUnlocked(handler: (id: String) -> Unit)
}

/** Engine event scripts receive through [ScriptEvents.on]; [ScriptAchievements.onUnlocked] is the typed form. */
object ScriptAchievementEvents {
    /** An achievement was unlocked; the payload is its id. */
    const val UNLOCKED = "achievements.unlocked"
}

/** No achievements (tests, tools): nothing is ever unlocked. */
object NoScriptAchievements : ScriptAchievements {
    override fun report(id: String, amount: Int) = Unit
    override fun unlock(id: String) = Unit
    override fun progress(id: String): Int = 0
    override fun goal(id: String): Int = 0
    override fun isUnlocked(id: String): Boolean = false
    override fun onUnlocked(handler: (id: String) -> Unit) = Unit
}
