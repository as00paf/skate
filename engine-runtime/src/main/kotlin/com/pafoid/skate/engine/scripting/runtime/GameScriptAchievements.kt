package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.scripting.api.ScriptAchievementEvents
import com.pafoid.skate.engine.scripting.api.ScriptAchievements

/** [ScriptAchievements] over the engine's [AchievementService]; [on] registers an event handler owned by the script. */
class GameScriptAchievements(
    private val service: AchievementService,
    private val on: (String, (Any?) -> Unit) -> Unit,
) : ScriptAchievements {
    override fun report(id: String, amount: Int) = service.report(id, amount)

    override fun unlock(id: String) = service.unlock(id)

    override fun progress(id: String): Int = service.progress(id)

    override fun goal(id: String): Int = service.goal(id)

    override fun isUnlocked(id: String): Boolean = service.isUnlocked(id)

    override fun onUnlocked(handler: (id: String) -> Unit) =
        on(ScriptAchievementEvents.UNLOCKED) { payload -> handler(payload.toString()) }
}
