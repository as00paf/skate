package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.events.Event
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/** Why a skill cannot be unlocked. */
enum class SkillRefusal { UNKNOWN, MAX_RANK, EXCLUDED, LOCKED_BY_SKILL, LEVEL, QUEST, POINTS }

const val DEFAULT_SKILL_PROFILE = "player"

/** Starts the name of a profile that belongs to one object: it ends with the scene and is not saved. */
const val PRIVATE_SKILL_PROFILE = "private:"

/**
 * Progress in one game's [SkillSet], by named profile and not by game object, so that it survives a scene change.
 * Kept per save slot in the `skills` section. Unknown ids are warned about once and ignored.
 */
@Suppress("TooManyFunctions")
class SkillService(
    private val publish: (Event) -> Unit = {},
    private val warn: (String) -> Unit = {},
    private val questCompleted: (String) -> Boolean = { false },
) : SaveParticipant {
    private var definitions: Map<String, SkillDefinition> = emptyMap()
    private val profiles = LinkedHashMap<String, SkillProgress>()
    private val warned = HashSet<String>()

    /** The skills in use: an empty set when the last one defined was invalid. */
    var set = SkillSet()
        private set

    fun define(set: SkillSet) {
        val problems = set.validate()
        if (problems.isNotEmpty()) warn("Skills ignored: ${problems.joinToString("; ")}")
        this.set = if (problems.isEmpty()) set else SkillSet()
        this.set.warnings().forEach(warn)
        definitions = this.set.skills.associateBy { it.id }
        profiles.values.forEach { it.retain(definitions) }
        warned.clear()
    }

    fun definition(skill: String): SkillDefinition? = definitions[skill]

    fun progress(profile: String = DEFAULT_SKILL_PROFILE): SkillProgress =
        profiles.getOrPut(profile) { SkillProgress { set.levels } }

    /** Null when the next rank of [skill] can be unlocked. */
    fun canUnlock(profile: String, skill: String): SkillRefusal? {
        val wanted = definitions[skill] ?: return SkillRefusal.UNKNOWN
        val progress = progress(profile)
        return when {
            progress.rank(skill) >= wanted.maxRank -> SkillRefusal.MAX_RANK
            isExcluded(wanted, progress) -> SkillRefusal.EXCLUDED
            !wanted.requirementsMet(progress::rank) -> SkillRefusal.LOCKED_BY_SKILL
            progress.level < wanted.requiresLevel -> SkillRefusal.LEVEL
            !wanted.requiresQuests.all(questCompleted) -> SkillRefusal.QUEST
            progress.points < wanted.cost -> SkillRefusal.POINTS
            else -> null
        }
    }

    /** Buys one rank; false when [canUnlock] refuses it. */
    fun unlock(profile: String, skill: String): Boolean {
        val wanted = known(skill) ?: return false
        val allowed = canUnlock(profile, skill) == null
        if (allowed) {
            progress(profile).buyRank(skill, wanted.cost)
            publishUnlocked(profile, wanted)
        }
        return allowed
    }

    /** Gives one rank for free and without checks, up to the skill's last one. It is never taken back. */
    fun grant(profile: String, skill: String): Boolean {
        val wanted = known(skill) ?: return false
        val allowed = progress(profile).rank(skill) < wanted.maxRank
        if (allowed) {
            progress(profile).grantRank(skill)
            publishUnlocked(profile, wanted)
        }
        return allowed
    }

    /** False when the game has no refunds, the skill has no bought rank, or another unlocked skill needs it. */
    fun canRefund(profile: String, skill: String): Boolean {
        val progress = progress(profile)
        return set.refunds && progress.boughtRanks(skill) > 0 &&
            !breaksRequirement(profile, mapOf(skill to progress.rank(skill) - 1))
    }

    /** Takes back the last bought rank for the points it cost. */
    fun refund(profile: String, skill: String): Boolean {
        val refunded = known(skill) ?: return false
        val allowed = canRefund(profile, skill)
        if (allowed) {
            val points = progress(profile).removeBoughtRank(skill)
            publish(SkillRefunded(profile, refunded, progress(profile).rank(skill), points))
        }
        return allowed
    }

    /**
     * Takes back every bought rank of [tree], or of every tree when null; granted ranks stay. Refused like a refund
     * when an unlocked skill needs one of them. False when nothing changed.
     */
    fun respec(profile: String, tree: String? = null): Boolean {
        if (tree != null && set.trees.none { it.id == tree }) {
            warnOnce("Unknown skill tree '$tree'")
            return false
        }
        val progress = progress(profile)
        val cleared = definitions.values.filter { (tree == null || it.tree == tree) && progress.boughtRanks(it.id) > 0 }
        val ranksAfter = cleared.associate { it.id to progress.grantedRanks(it.id) }
        val allowed = set.refunds && cleared.isNotEmpty() && !breaksRequirement(profile, ranksAfter)
        if (allowed) {
            val refunds = cleared.map { skill ->
                val points = (1..progress.boughtRanks(skill.id)).sumOf { progress.removeBoughtRank(skill.id) }
                SkillRefunded(profile, skill, progress.rank(skill.id), points)
            }
            refunds.forEach(publish)
        }
        return allowed
    }

    /** Can pass several levels at once. The levels and points are all in place before the events go out. */
    fun addXp(profile: String, amount: Long) {
        val progress = progress(profile)
        val before = progress.level
        val used = progress.addXp(amount)
        if (used <= 0) return
        publish(SkillXpGained(profile, used))
        val levels = set.levels
        for (level in before + 1..progress.level) publish(SkillLevelUp(profile, level, levels.pointsPerLevel))
    }

    fun addPoints(profile: String, amount: Int) = progress(profile).addPoints(amount.coerceAtLeast(0))

    /** Puts [skill] in [slot], or empties it when null. Either replaces the default of [SkillsComponent.slots]. */
    fun setSlot(profile: String, slot: String, skill: String?) {
        if (skill == null || known(skill) != null) progress(profile).setSlot(slot, skill)
    }

    /** Gives [slot] back to the default of [SkillsComponent.slots]. */
    fun resetSlot(profile: String, slot: String) = progress(profile).resetSlot(slot)

    fun startCooldown(profile: String, skill: String) {
        val active = known(skill)?.active ?: return
        progress(profile).startCooldown(skill, active.cooldown)
    }

    /** Counts the cooldowns down by [dt] seconds. */
    fun update(dt: Float) {
        val ready = profiles.flatMap { (name, progress) ->
            progress.tick(dt).mapNotNull { definitions[it] }.map { SkillReady(name, it) }
        }
        ready.forEach(publish)
    }

    /** Forgets everything about [profile], or about every profile when null. */
    fun reset(profile: String? = null) {
        if (profile == null) profiles.values.forEach { it.clear() } else profiles[profile]?.clear()
    }

    /** Forgets the profiles whose name starts with [PRIVATE_SKILL_PROFILE]. */
    internal fun forgetPrivate() {
        profiles.keys.removeAll(::isPrivate)
    }

    private fun isPrivate(profile: String) = profile.startsWith(PRIVATE_SKILL_PROFILE)

    private fun publishUnlocked(profile: String, skill: SkillDefinition) =
        publish(SkillUnlocked(profile, skill, progress(profile).rank(skill.id)))

    private fun isExcluded(skill: SkillDefinition, progress: SkillProgress): Boolean =
        progress.ranks.keys.any { it in skill.excludes || skill.id in definitions[it]?.excludes.orEmpty() }

    /** Whether an unlocked skill that meets its requirements would stop meeting them with the ranks in [changed]. */
    private fun breaksRequirement(profile: String, changed: Map<String, Int>): Boolean {
        val now = progress(profile)::rank
        val after = { id: String -> changed[id] ?: now(id) }
        return definitions.values.any { after(it.id) > 0 && it.requirementsMet(now) && !it.requirementsMet(after) }
    }

    private fun known(skill: String): SkillDefinition? {
        val definition = definitions[skill]
        if (definition == null) warnOnce("Unknown skill '$skill'")
        return definition
    }

    private fun warnOnce(message: String) {
        if (warned.add(message)) warn(message)
    }

    override fun write(save: SaveGame) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            val saved = profiles.filterKeys { !isPrivate(it) }
            out.writeInt(saved.size)
            for ((name, progress) in saved) {
                out.writeUTF(name)
                progress.write(out)
            }
        }
        save.put(SECTION, bytes.toByteArray())
    }

    /**
     * A save without the section, or an unreadable one, loads as no progress. Skills no longer defined are dropped and
     * their points returned; a skill whose requirements are no longer met is kept. Private profiles are left alone.
     */
    override fun read(save: SaveGame) {
        clearSaved()
        val bytes = save[SECTION] ?: return
        try {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                repeat(input.readInt()) { progress(input.readUTF()).read(input) }
            }
            profiles.values.forEach { it.retain(definitions) }
        } catch (e: IOException) {
            clearSaved()
            warn("The save's skills are unreadable and were not loaded: ${e.message}")
        }
    }

    private fun clearSaved() = profiles.filterKeys { !isPrivate(it) }.values.forEach { it.clear() }

    companion object {
        val SECTION = SaveSections.game("skills")
    }
}
