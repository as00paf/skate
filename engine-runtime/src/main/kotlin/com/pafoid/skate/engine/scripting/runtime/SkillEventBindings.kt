package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.skills.SkillActivated
import com.pafoid.skate.engine.gameplay.skills.SkillLevelUp
import com.pafoid.skate.engine.gameplay.skills.SkillReady
import com.pafoid.skate.engine.gameplay.skills.SkillRefunded
import com.pafoid.skate.engine.gameplay.skills.SkillUnlocked
import com.pafoid.skate.engine.gameplay.skills.SkillXpGained
import kotlin.reflect.KClass

/** A read-only map with its own type, so that a script's own event of the same name is never taken for the engine's. */
internal class SkillEventPayload(fields: Map<String, Any?>) : Map<String, Any?> by fields

/** The skill events scripts receive through `ctx.events.on`; a skill is given by its id. */
internal object SkillEventBindings {
    const val UNLOCKED = "skill.unlocked"
    const val LEVEL_UP = "skill.level.up"
    const val ACTIVATED = "skill.activated"

    val types: List<KClass<out Event>> = listOf(
        SkillUnlocked::class, SkillRefunded::class, SkillXpGained::class, SkillLevelUp::class, SkillActivated::class,
        SkillReady::class,
    )

    fun scriptEventOf(event: Event, env: ScriptFacadeEnv): Pair<String, Any>? {
        val fields = when (event) {
            is SkillUnlocked -> mapOf("profile" to event.profile, "skill" to event.skill.id, "rank" to event.rank)
            is SkillRefunded -> mapOf(
                "profile" to event.profile, "skill" to event.skill.id, "rank" to event.rank, "points" to event.points,
            )
            is SkillXpGained -> mapOf("profile" to event.profile, "amount" to event.amount)
            is SkillLevelUp -> mapOf("profile" to event.profile, "level" to event.level, "points" to event.points)
            is SkillActivated -> mapOf(
                "owner" to (event.owner as? GameObject)?.let { ScriptEntityImpl(it, env) },
                "skill" to event.skill.id, "rank" to event.rank,
            )
            is SkillReady -> mapOf("profile" to event.profile, "skill" to event.skill.id)
            else -> null
        }
        return fields?.let { event.eventName to SkillEventPayload(it) }
    }
}
