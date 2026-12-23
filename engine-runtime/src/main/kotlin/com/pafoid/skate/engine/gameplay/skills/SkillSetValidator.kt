package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.gameplay.hasRequirementCycle

internal class SkillSetValidator(private val set: SkillSet) {
    private val byId = set.skills.associateBy { it.id }
    private val treeIds = set.trees.map { it.id }.toSet()

    fun problems(): List<String> = buildList {
        addAll(idProblems("tree", set.trees.map { it.id }))
        addAll(idProblems("skill", set.skills.map { it.id }))
        addAll(levelProblems())
        for (skill in set.skills) {
            addAll(numberProblems(skill))
            addAll(referenceProblems(skill))
        }
        addAll(cellProblems())
        val cyclic = hasRequirementCycle(byId.keys) { id -> byId[id]?.requires.orEmpty().map { it.skill } }
        if (cyclic) add("Skill requirements form a cycle")
    }

    fun warnings(quests: Set<String>?, stats: Set<String>?): List<String> = set.skills.flatMap { skill ->
        buildList {
            val active = skill.active
            val changed = (skill.modifiers + active?.modifiers.orEmpty()).map { it.stat }.toSet()
            val costStat = active?.costStat.orEmpty()
            if (costStat.isNotEmpty() && costStat in changed) {
                add("Skill '${skill.id}' changes the stat '$costStat' it costs")
            }
            if (skill.requiresLevel > set.levels.maxLevel) {
                add("Skill '${skill.id}' requires level ${skill.requiresLevel}, above the last one")
            }
            if (quests != null) {
                (skill.requiresQuests - quests).forEach { add("Skill '${skill.id}' requires unknown quest '$it'") }
            }
            if (stats != null) {
                val used = if (costStat.isEmpty()) changed else changed + costStat
                (used - stats).forEach { add("Skill '${skill.id}' uses unknown stat '$it'") }
            }
        }
    }

    private fun idProblems(kind: String, ids: List<String>): List<String> {
        val blank = if (ids.any { it.isBlank() }) listOf("A $kind has a blank id") else emptyList()
        val repeated = ids.filter { it.isNotBlank() }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        return blank + repeated.map { "The $kind '$it' is defined twice" }
    }

    private fun levelProblems(): List<String> = buildList {
        val levels = set.levels
        if (levels.maxLevel < 1) add("The last level is ${levels.maxLevel}, below 1")
        if (levels.baseXp < 1) add("The first level needs ${levels.baseXp} XP, below 1")
        if (!levels.growth.isFinite() || levels.growth <= 0) add("The XP growth ${levels.growth} is not above 0")
        if (levels.pointsPerLevel < 0) add("Levels give negative points")
        if (levels.startingPoints < 0) add("The starting points are negative")
    }

    private fun numberProblems(skill: SkillDefinition): List<String> = buildList {
        val name = "Skill '${skill.id}'"
        if (skill.column < 0 || skill.row < 0) add("$name has a negative column or row")
        if (skill.maxRank < 1) add("$name has max rank ${skill.maxRank}, below 1")
        if (skill.cost < 0) add("$name has a negative cost")
        if (skill.requiresLevel < 1) add("$name requires level ${skill.requiresLevel}, below 1")
        val active = skill.active
        val times = listOfNotNull(active?.cooldown, active?.costAmount, active?.duration)
        if (times.any { !it.isFinite() || it < 0f }) {
            add("$name has a negative or non-finite cooldown, cost amount or duration")
        }
        if ((skill.modifiers + active?.modifiers.orEmpty()).any { !it.amount.isFinite() }) {
            add("$name has a non-finite modifier")
        }
    }

    private fun referenceProblems(skill: SkillDefinition): List<String> = buildList {
        val name = "Skill '${skill.id}'"
        if (skill.tree !in treeIds) add("$name is in unknown tree '${skill.tree}'")
        for (requirement in skill.requires) {
            val required = byId[requirement.skill]
            if (required == null) {
                add("$name requires unknown skill '${requirement.skill}'")
            } else {
                if (requirement.rank !in 1..required.maxRank) {
                    add("$name requires rank ${requirement.rank} of '${required.id}', which has ${required.maxRank}")
                }
                if (required.id in skill.excludes || skill.id in required.excludes) {
                    add("$name requires '${required.id}' and excludes it")
                }
            }
        }
        (skill.excludes - byId.keys).forEach { add("$name excludes unknown skill '$it'") }
        if (skill.id in skill.excludes) add("$name excludes itself")
    }

    private fun cellProblems(): List<String> = set.skills
        .groupBy { Triple(it.tree, it.column, it.row) }
        .filterValues { it.size > 1 }
        .map { (cell, skills) ->
            val names = skills.joinToString { "'${it.id}'" }
            "Skills $names share column ${cell.second}, row ${cell.third} of tree '${cell.first}'"
        }
}
