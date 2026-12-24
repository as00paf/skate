package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.systems.InputSampleSystem
import com.pafoid.skate.engine.ecs.systems.StatsSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.stats.StatEntry
import com.pafoid.skate.engine.gameplay.stats.StatModifier
import com.pafoid.skate.engine.getComponent
import kotlin.reflect.KClass

/** Why an active skill cannot be used. */
enum class SkillUseRefusal { NO_SKILLS, UNKNOWN, PASSIVE, LOCKED, COOLDOWN, COST }

/**
 * Gives characters their starting skills, keeps the passive bonuses of their [SkillsComponent] on their stats, counts
 * cooldowns down and uses the skill of a pressed slot. What an active skill does beyond its cost and timed bonuses is
 * game code, on [SkillActivated].
 */
@Suppress("TooManyFunctions")
class SkillsSystem(
    private val skills: SkillService,
    private val publish: (Event) -> Unit,
    private val warn: (String) -> Unit = {},
) : System() {
    override val runsAfter: List<KClass<out System>> get() = listOf(InputSampleSystem::class, StatsSystem::class)

    private val characters = query(SkillsComponent::class)
    private val passives = HashMap<SkillsComponent, PassiveModifiers>()
    private val live = HashSet<SkillsComponent>()
    private val warned = HashSet<String>()

    override fun init(scene: Scene) {
        super.init(scene)
        passives.clear()
        warned.clear()
        skills.forgetPrivate()
    }

    override fun update(dt: Float) {
        skills.update(dt)
        live.clear()
        characters.forEach { go ->
            val component = go.getComponent<SkillsComponent>()?.takeIf { it.enabled } ?: return@forEach
            live += component
            grantStartingSkills(component)
            syncPassives(go, component)
            useSlots(go, component)
        }
        dropPassivesOfTheGone()
    }

    /** Null when [owner] can use [skill] now. */
    fun canActivate(owner: GameObject, skill: String): SkillUseRefusal? {
        val component = skillsOf(owner)
        val active = skills.definition(skill)?.active
        return when {
            component == null -> SkillUseRefusal.NO_SKILLS
            skills.definition(skill) == null -> SkillUseRefusal.UNKNOWN
            active == null -> SkillUseRefusal.PASSIVE
            progressOf(component).rank(skill) == 0 -> SkillUseRefusal.LOCKED
            progressOf(component).cooldown(skill) > 0f -> SkillUseRefusal.COOLDOWN
            !canPay(owner, active) -> SkillUseRefusal.COST
            else -> null
        }
    }

    /**
     * Uses [skill]: takes its cost, starts its cooldown and its timed bonuses, and publishes [SkillActivated]. A
     * refusal changes nothing. Using it again while its bonuses last only restarts their time.
     */
    fun activate(owner: GameObject, skill: String): SkillUseRefusal? {
        val refusal = canActivate(owner, skill)
        val component = skillsOf(owner)
        val definition = skills.definition(skill)
        val active = definition?.active
        if (refusal == null && component != null && active != null) {
            skills.startCooldown(component.profileName, skill)
            owner.getComponent<StatsComponent>()?.let { pay(it, active) }
            addTimedModifiers(owner, definition, active)
            publish(SkillActivated(owner, definition, progressOf(component).rank(skill)))
        }
        return refusal
    }

    private fun skillsOf(owner: GameObject): SkillsComponent? =
        owner.getComponent<SkillsComponent>()?.takeIf { it.enabled }

    private fun progressOf(component: SkillsComponent): SkillProgress = skills.progress(component.profileName)

    private fun grantStartingSkills(component: SkillsComponent) {
        for (id in component.granted) {
            val skill = id.trim()
            if (skill.isNotEmpty() && progressOf(component).grantedRanks(skill) == 0) {
                skills.grant(component.profileName, skill)
            }
        }
    }

    private fun syncPassives(go: GameObject, component: SkillsComponent) {
        val progress = progressOf(component)
        val set = go.getComponent<StatsComponent>()?.set
        if (set == null) {
            passives.remove(component)
            skills.set.skills.firstOrNull { it.modifiers.isNotEmpty() && progress.rank(it.id) > 0 }?.let {
                warnOnce("'${go.name}' has skill '${it.id}' but no Stats component for its bonuses")
            }
            return
        }
        val current = passives[component]?.takeIf { it.set === set }
            ?: PassiveModifiers(set).also { passives[component] = it }
        current.sync(skills, progress::rank) { skill, stat -> warnUndeclared(go, skill, stat) }
    }

    private fun useSlots(go: GameObject, component: SkillsComponent) {
        val input = (sequenceOf(go) + go.ancestors()).firstNotNullOfOrNull { it.getComponent<InputStateComponent>() }
        if (input == null || input.source != InputSource.LOCAL) return
        for ((action, skill) in component.slotSkills(progressOf(component))) {
            if (input.action(action).pressed) activate(go, skill)
        }
    }

    /** Components that were removed or disabled, or whose object was. */
    private fun dropPassivesOfTheGone() {
        passives.keys.filter { it !in live }.forEach { passives.remove(it)?.clear() }
    }

    private fun canPay(owner: GameObject, active: ActiveSkill): Boolean {
        if (active.costStat.isEmpty() || active.costAmount <= 0f) return true
        val stats = owner.getComponent<StatsComponent>()?.takeIf { isSpendable(it, active.costStat) }
        if (stats == null) warnOnce("'${owner.name}' cannot pay for skills: it has no plain stat '${active.costStat}'")
        return stats != null && stats.set.value(active.costStat) >= active.costAmount
    }

    /** A derived stat has no base value to take the cost from. */
    private fun isSpendable(stats: StatsComponent, stat: String): Boolean =
        stat in stats.set.names &&
            stats.stats.mapNotNull(StatEntry::parse).none { it.name == stat && it.derivedFrom.isNotEmpty() }

    private fun pay(stats: StatsComponent, active: ActiveSkill) {
        if (active.costStat.isEmpty() || active.costAmount <= 0f) return
        stats.set.setBase(active.costStat, stats.set.base(active.costStat) - active.costAmount)
    }

    private fun addTimedModifiers(owner: GameObject, skill: SkillDefinition, active: ActiveSkill) {
        val set = owner.getComponent<StatsComponent>()?.set
        if (set == null || active.duration <= 0f) return
        active.modifiers.forEachIndexed { index, modifier ->
            if (modifier.stat !in set.names) warnUndeclared(owner, skill, modifier.stat)
            val key = "skill.active:${skill.id}:$index"
            set.addModifier(
                StatModifier(modifier.stat, modifier.op, modifier.amount, key, active.duration, stackKey = key),
            )
        }
    }

    private fun warnUndeclared(owner: GameObject, skill: SkillDefinition, stat: String) =
        warnOnce("Skill '${skill.id}' changes the stat '$stat', which '${owner.name}' does not declare")

    private fun warnOnce(message: String) {
        if (warned.add(message)) warn(message)
    }
}
