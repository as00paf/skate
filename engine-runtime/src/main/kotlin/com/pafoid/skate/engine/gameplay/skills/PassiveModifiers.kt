package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.gameplay.stats.StatModifier
import com.pafoid.skate.engine.gameplay.stats.StatModifierHandle
import com.pafoid.skate.engine.gameplay.stats.StatSet

/** The passive bonuses a character's skills keep on [set], one group of modifiers per rank. */
internal class PassiveModifiers(val set: StatSet) {
    private class Applied(val skill: SkillDefinition) {
        val ranks = ArrayList<List<StatModifierHandle>>()
    }

    private val applied = LinkedHashMap<String, Applied>()

    /** Adds and removes only the ranks that changed, so a stat never drops during a rank-up. */
    fun sync(skills: SkillService, rank: (String) -> Int, undeclared: (SkillDefinition, String) -> Unit) {
        applied.values.filter { it.skill !== skills.definition(it.skill.id) }.forEach { remove(it) }
        for (skill in skills.set.skills) {
            val wanted = rank(skill.id)
            if (skill.modifiers.isNotEmpty() && (wanted > 0 || skill.id in applied)) {
                setRanks(skill, wanted, undeclared)
            }
        }
    }

    private fun setRanks(skill: SkillDefinition, wanted: Int, undeclared: (SkillDefinition, String) -> Unit) {
        val ranks = applied.getOrPut(skill.id) {
            set.removeBySource(source(skill))
            Applied(skill)
        }.ranks
        if (ranks.size < wanted) {
            skill.modifiers.map { it.stat }.filter { it !in set.names }.forEach { undeclared(skill, it) }
        }
        while (ranks.size < wanted) ranks += addRank(skill)
        while (ranks.size > wanted) ranks.removeAt(ranks.lastIndex).forEach(set::removeModifier)
    }

    fun clear() = applied.values.toList().forEach(::remove)

    private fun remove(entry: Applied) {
        entry.ranks.flatten().forEach(set::removeModifier)
        applied.remove(entry.skill.id)
    }

    private fun addRank(skill: SkillDefinition): List<StatModifierHandle> =
        skill.modifiers.map { set.addModifier(StatModifier(it.stat, it.op, it.amount, source(skill))) }

    private fun source(skill: SkillDefinition) = "skill:${skill.id}"
}
