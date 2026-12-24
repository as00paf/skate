package com.pafoid.skate.engine.gameplay.skills

enum class SkillNodeState { LOCKED, AVAILABLE, UNLOCKED, MAXED }

data class SkillNode(
    val id: String,
    val nameKey: String,
    val descriptionKey: String,
    val icon: String,
    val column: Int,
    val row: Int,
    val state: SkillNodeState,
    val rank: Int,
    val maxRank: Int,
    val cost: Int,
    val active: Boolean,
    /** Why the next rank cannot be unlocked; null when it can. */
    val refusal: SkillRefusal?,
    val refundable: Boolean,
    /** The shown skills of the same tree this one requires. */
    val links: List<String>,
)

fun SkillService.stateOf(profile: String, skill: String): SkillNodeState {
    val refusal = canUnlock(profile, skill)
    return when {
        refusal == SkillRefusal.MAX_RANK -> SkillNodeState.MAXED
        progress(profile).rank(skill) > 0 -> SkillNodeState.UNLOCKED
        refusal == null -> SkillNodeState.AVAILABLE
        else -> SkillNodeState.LOCKED
    }
}

/**
 * What a skill tree widget shows, read from a [SkillService]: no widget code, so the runtime UI only renders it.
 * Hidden skills stay out until they have a rank.
 */
class SkillTreeView(private val skills: SkillService, private val profile: String = DEFAULT_SKILL_PROFILE) {
    val trees: List<SkillTree> get() = skills.set.trees

    val points: Int get() = skills.progress(profile).points

    fun nodes(tree: String): List<SkillNode> {
        val progress = skills.progress(profile)
        val shown = skills.set.skills.filter { it.tree == tree && (!it.hidden || progress.rank(it.id) > 0) }
        val ids = shown.map { it.id }.toSet()
        return shown.map { node(it, progress.rank(it.id), ids) }
    }

    private fun node(skill: SkillDefinition, rank: Int, shown: Set<String>): SkillNode {
        val refusal = skills.canUnlock(profile, skill.id)
        return SkillNode(
            skill.id, skill.nameKey, skill.descriptionKey, skill.icon, skill.column, skill.row,
            skills.stateOf(profile, skill.id), rank,
            skill.maxRank, skill.cost, skill.active != null, refusal, skills.canRefund(profile, skill.id),
            skill.requires.map { it.skill }.filter { it in shown },
        )
    }
}
