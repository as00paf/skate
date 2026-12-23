package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.events.Event

/** [rank] is the skill's new rank; each rank publishes one. */
data class SkillUnlocked(val profile: String, val skill: SkillDefinition, val rank: Int) : Event("skill.unlocked")

/** [rank] is what is left of the skill, [points] what came back. */
data class SkillRefunded(val profile: String, val skill: SkillDefinition, val rank: Int, val points: Int) :
    Event("skill.refunded")

/** [amount] leaves out the XP above the last level. */
data class SkillXpGained(val profile: String, val amount: Long) : Event("skill.xp.gained")

/** Published once for each level reached, with the [points] it gave. */
data class SkillLevelUp(val profile: String, val level: Int, val points: Int) : Event("skill.level.up")

/** [owner] used the active [skill]; game code gives it its effect. */
data class SkillActivated(val owner: Any?, val skill: SkillDefinition, val rank: Int) : Event("skill.activated")

/** The skill's cooldown ended. */
data class SkillReady(val profile: String, val skill: SkillDefinition) : Event("skill.ready")
