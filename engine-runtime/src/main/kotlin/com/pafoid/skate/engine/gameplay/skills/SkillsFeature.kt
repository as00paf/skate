package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.gameplay.BuiltInFeature
import com.pafoid.skate.engine.gameplay.quests.QuestCompleted

/** Skills in every project: the slot actions, the [SkillsSystem] and the XP and points that quests give. */
class SkillsFeature : BuiltInFeature {
    override fun register() = SkillSlots.register()

    override fun install(engine: Engine) {
        val systems = engine.systemManager
        if (systems.getSystem<SkillsSystem>() != null) return
        systems.addSystem(
            SkillsSystem(engine.skills, engine.eventSystem::publish) { engine.logger.log(it, LogLevel.WARN) },
        )
        engine.eventSystem.subscribe<QuestCompleted> { SkillRewards.pay(it.quest, engine.skills) }
    }
}
