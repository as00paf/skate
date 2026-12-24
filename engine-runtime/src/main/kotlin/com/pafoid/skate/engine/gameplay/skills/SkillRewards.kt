package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestReward

/** The [QuestReward] kinds the engine pays by itself; [QuestReward.id] names the profile, blank for the default one. */
object SkillRewards {
    const val XP = "xp"
    const val POINTS = "skillPoints"

    fun pay(quest: QuestDefinition, skills: SkillService) {
        for (reward in quest.rewards) {
            val profile = reward.id.trim().ifEmpty { DEFAULT_SKILL_PROFILE }
            when (reward.kind) {
                XP -> skills.addXp(profile, reward.amount.toLong())
                POINTS -> skills.addPoints(profile, reward.amount)
            }
        }
    }
}
