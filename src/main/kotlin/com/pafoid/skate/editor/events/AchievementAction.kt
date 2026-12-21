package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

/** Achievements window requests, run by AchievementActionHandler. A null [id] resets every achievement. */
sealed class AchievementAction(eventName: String) : Event(eventName) {
    data class Unlock(val id: String) : AchievementAction("achievements.unlock")

    data class Reset(val id: String?) : AchievementAction("achievements.reset")
}
