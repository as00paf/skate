package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition

internal object AchievementDefaults {
    fun achievement(existing: List<AchievementDefinition>): AchievementDefinition {
        val taken = existing.map { it.id }.toSet()
        val id = generateSequence(1) { it + 1 }.map { "achievement_$it" }.first { it !in taken }
        return AchievementDefinition(id, "achievement.$id.title", "achievement.$id.description")
    }
}
