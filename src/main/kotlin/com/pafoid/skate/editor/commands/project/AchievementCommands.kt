package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.platform.Achievements

sealed class AchievementStateCommand(
    private val achievements: Achievements,
    ids: List<String>,
    private val unlocked: Boolean,
) : Command {
    private val changed = ids.distinct().filter { achievements.isUnlocked(it) != unlocked }

    val isNoOp: Boolean get() = changed.isEmpty()

    override fun execute() = changed.forEach { apply(it, unlocked) }

    override fun undo() = changed.forEach { apply(it, !unlocked) }

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = changed.joinToString()

    private fun apply(id: String, state: Boolean) {
        if (state) achievements.unlock(id) else achievements.clear(id)
    }
}

class UnlockAchievementCommand(achievements: Achievements, ids: List<String>) :
    AchievementStateCommand(achievements, ids, true)

class ResetAchievementCommand(achievements: Achievements, ids: List<String>) :
    AchievementStateCommand(achievements, ids, false)
