package com.pafoid.skate.editor.ui.windows.project.skills

import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillRequirement
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree

data class SkillCell(val column: Int, val row: Int)

@Suppress("TooManyFunctions")
object SkillEdits {
    private const val NEW_SKILL_COLUMNS = 4

    fun addTree(set: SkillSet): SkillSet {
        val id = unique("tree", set.trees.map { it.id }.toSet())
        return set.copy(trees = set.trees + SkillTree(id, "skill.$id.name"))
    }

    fun updateTree(set: SkillSet, id: String, tree: SkillTree): SkillSet = set.copy(
        trees = set.trees.map { if (it.id == id) tree else it },
        skills = set.skills.map { if (it.tree == id) it.copy(tree = tree.id) else it },
    )

    fun removeTree(set: SkillSet, id: String): SkillSet {
        val removed = set.skills.filter { it.tree == id }
        return removed.fold(set.copy(trees = set.trees.filter { it.id != id })) { left, skill ->
            removeSkill(left, skill.id)
        }
    }

    fun addSkill(set: SkillSet, tree: String, cell: SkillCell = freeCell(set, tree)): SkillSet {
        val id = unique("skill", set.skills.map { it.id }.toSet())
        val skill = SkillDefinition(
            id, tree, "skill.$id.name", "skill.$id.description", column = cell.column, row = cell.row,
        )
        return set.copy(skills = set.skills + skill)
    }

    fun updateSkill(set: SkillSet, id: String, skill: SkillDefinition): SkillSet {
        val before = set.skills.first { it.id == id }
        val there = at(set, skill.tree, skill.cell)?.takeIf { it.id != id }
        val changedTree = skill.tree != before.tree
        val placed = if (changedTree && there != null) skill.placedAt(freeCell(set, skill.tree)) else skill
        val replaced = set.copy(
            skills = set.skills.map {
                when (it.id) {
                    id -> placed
                    there?.id -> if (changedTree) it else it.placedAt(before.cell)
                    else -> it
                }
            },
        )
        if (skill.id == id) return replaced
        return replaced.copy(skills = replaced.skills.map { it.renamed(id, skill.id) })
    }

    fun removeSkill(set: SkillSet, id: String): SkillSet = set.copy(
        skills = set.skills.filter { it.id != id }.map { skill ->
            skill.copy(requires = skill.requires.filter { it.skill != id }, excludes = skill.excludes - id)
        },
    )

    fun move(set: SkillSet, id: String, to: SkillCell): SkillSet =
        updateSkill(set, id, set.skills.first { it.id == id }.placedAt(to))

    fun requirable(set: SkillSet, skill: SkillDefinition): List<String> = set.skills
        .filter { other -> !linked(skill, other) && !needs(set, other.id, skill.id) }
        .map { it.id }

    fun excludable(set: SkillSet, skill: SkillDefinition): List<String> =
        set.skills.filter { !linked(skill, it) && !linked(it, skill) }.map { it.id }

    private fun linked(a: SkillDefinition, b: SkillDefinition) =
        a.id == b.id || a.requires.any { it.skill == b.id } || b.id in a.excludes || a.id in b.excludes

    private fun needs(set: SkillSet, skill: String, required: String): Boolean {
        val byId = set.skills.associateBy { it.id }
        val seen = HashSet<String>()
        val pending = ArrayDeque(listOf(skill))
        while (pending.isNotEmpty()) {
            val id = pending.removeLast()
            if (id == required) return true
            if (seen.add(id)) byId[id]?.requires?.mapTo(pending) { it.skill }
        }
        return false
    }

    private fun freeCell(set: SkillSet, tree: String): SkillCell =
        generateSequence(0) { it + 1 }.map { SkillCell(it % NEW_SKILL_COLUMNS, it / NEW_SKILL_COLUMNS) }
            .first { at(set, tree, it) == null }

    private fun at(set: SkillSet, tree: String, cell: SkillCell): SkillDefinition? =
        set.skills.firstOrNull { it.tree == tree && it.cell == cell }

    private fun SkillDefinition.placedAt(cell: SkillCell) = copy(column = cell.column, row = cell.row)

    private fun SkillDefinition.renamed(from: String, to: String) = copy(
        requires = requires.map { if (it.skill == from) SkillRequirement(to, it.rank) else it },
        excludes = excludes.map { if (it == from) to else it },
    )

    private fun unique(prefix: String, taken: Set<String>) =
        generateSequence(1) { it + 1 }.map { "${prefix}_$it" }.first { it !in taken }
}

val SkillDefinition.cell: SkillCell get() = SkillCell(column, row)
