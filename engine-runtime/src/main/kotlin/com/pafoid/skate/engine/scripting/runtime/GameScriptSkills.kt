package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.skills.SkillProgress
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.gameplay.skills.SkillsSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.NoScriptSkills
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptSkillRefusals
import com.pafoid.skate.engine.scripting.api.ScriptSkills

/** The engine side of `ctx.skills`; [system], read at each call, uses the active skills. */
class ScriptSkillServices(val progress: SkillService, val system: () -> SkillsSystem?)

/** [ScriptSkills] over the Skills component of [target]; [on] registers an event handler owned by the script. */
@Suppress("TooManyFunctions")
class GameScriptSkills(
    private val target: GameObject,
    private val services: ScriptSkillServices,
    private val on: (String, (Any?) -> Unit) -> Unit,
    private val warn: (String) -> Unit,
) : ScriptSkills {
    private val service = services.progress
    private val warned = HashSet<String>()

    private val component: SkillsComponent?
        get() = target.getComponent<SkillsComponent>()?.takeIf { it.enabled }

    private val profile: String?
        get() = component?.profileName ?: run {
            warnOnce("'${target.name}' has no Skills component")
            null
        }

    private val progress: SkillProgress? get() = profile?.let(service::progress)

    override val level: Int get() = progress?.level ?: 0
    override val xp: Long get() = progress?.xp ?: 0
    override val xpToNext: Long get() = progress?.xpToNext ?: 0
    override val points: Int get() = progress?.points ?: 0

    override fun rank(skill: String): Int = profileFor(skill)?.let { service.progress(it).rank(skill) } ?: 0

    override fun canUnlock(skill: String): String {
        val profile = component?.profileName ?: return ScriptSkillRefusals.NO_SKILLS
        return codeOf(service.canUnlock(profile, skill))
    }

    override fun unlock(skill: String): Boolean = profileFor(skill)?.let { service.unlock(it, skill) } ?: false

    override fun refund(skill: String): Boolean = profileFor(skill)?.let { service.refund(it, skill) } ?: false

    override fun respec(tree: String): Boolean =
        profile?.let { service.respec(it, tree.ifEmpty { null }) } ?: false

    override fun grant(skill: String) {
        profileFor(skill)?.let { service.grant(it, skill) }
    }

    override fun addXp(amount: Long) {
        profile?.let { service.addXp(it, amount) }
    }

    override fun addPoints(amount: Int) {
        profile?.let { service.addPoints(it, amount) }
    }

    override fun activate(skill: String): Boolean {
        val system = services.system().takeIf { profileFor(skill) != null }
        return system != null && system.activate(target, skill) == null
    }

    override fun canActivate(skill: String): String {
        val system = services.system() ?: return ScriptSkillRefusals.NO_SKILLS
        return codeOf(system.canActivate(target, skill))
    }

    override fun cooldown(skill: String): Float =
        profileFor(skill)?.let { service.progress(it).cooldown(skill) } ?: 0f

    override fun setSlot(slot: String, skill: String) {
        if (skill.isEmpty()) {
            profile?.let { service.resetSlot(it, slot) }
        } else {
            profileFor(skill)?.let { service.setSlot(it, slot, skill) }
        }
    }

    override fun of(entity: ScriptEntity): ScriptSkills =
        (entity as? ScriptEntityImpl)?.let { GameScriptSkills(it.gameObject, services, on, warn) } ?: NoScriptSkills

    override fun onUnlocked(handler: (skill: String, rank: Int) -> Unit) =
        onMine(SkillEventBindings.UNLOCKED) { handler(it.getValue("skill") as String, it.getValue("rank") as Int) }

    override fun onLevelUp(handler: (level: Int, points: Int) -> Unit) =
        onMine(SkillEventBindings.LEVEL_UP) { handler(it.getValue("level") as Int, it.getValue("points") as Int) }

    override fun onActivated(handler: (skill: String, rank: Int) -> Unit) =
        on(SkillEventBindings.ACTIVATED) { payload ->
            val event = payload as? SkillEventPayload
            if ((event?.get("owner") as? ScriptEntity)?.id == target.uId) {
                handler(event.getValue("skill") as String, event.getValue("rank") as Int)
            }
        }

    /** Events of a profile reach every character that plays it. */
    private fun onMine(event: String, handler: (Map<String, Any?>) -> Unit) = on(event) { payload ->
        if (payload is SkillEventPayload && payload["profile"] == component?.profileName) handler(payload)
    }

    private fun profileFor(skill: String): String? {
        val profile = profile
        val isKnown = service.definition(skill) != null
        if (profile != null && !isKnown) warnOnce("Unknown skill '$skill'")
        return profile.takeIf { isKnown }
    }

    private fun codeOf(refusal: Enum<*>?): String = refusal?.name?.lowercase().orEmpty()

    private fun warnOnce(message: String) {
        if (warned.add(message)) warn(message)
    }
}
