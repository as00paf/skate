package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.gameplay.stats.StatOp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkillSetTest {
    private fun skill(id: String, column: Int = 0) = SkillDefinition(id, "t", "$id.name", "$id.desc", column = column)

    private fun skillSet(vararg skills: SkillDefinition, levels: LevelCurve = LevelCurve()) =
        SkillSet(listOf(SkillTree("t", "t.name")), skills.toList(), levels)

    private fun assertRefused(text: String, set: SkillSet) {
        val problems = set.validate()
        assertTrue(problems.any { text in it }, "expected '$text' in $problems")
    }

    @Test
    fun SkillSet_AcceptsAValidSetAndRoundTripsAsJson() {
        val dash = skill("dash", 1).copy(
            requires = listOf(SkillRequirement("feet", 2)),
            modifiers = listOf(SkillModifier("speed", StatOp.ADD, -1f)),
            active = ActiveSkill(3f, "mana", 10f, 5f, listOf(SkillModifier("speed", StatOp.MULTIPLY, 2f))),
        )
        val set = skillSet(skill("feet").copy(maxRank = 2), dash, levels = LevelCurve(10, 50, 1.2, 2, 1))
        assertEquals(emptyList<String>(), set.validate())
        assertEquals(set, SkillSet.decode(set.encode()))
    }

    @Test
    fun SkillSet_RefusesBlankAndRepeatedIds() {
        assertRefused("skill has a blank id", skillSet(skill("")))
        assertRefused("skill 'a' is defined twice", skillSet(skill("a"), skill("a", 1)))
        val tree = SkillTree("t", "t.name")
        assertRefused("tree 't' is defined twice", SkillSet(listOf(tree, tree)))
        assertRefused("tree has a blank id", SkillSet(listOf(SkillTree(" ", "t.name"))))
    }

    @Test
    fun SkillSet_RefusesUnknownReferences() {
        assertRefused("unknown tree 'x'", skillSet(skill("a").copy(tree = "x")))
        assertRefused("requires unknown skill 'x'", skillSet(skill("a").copy(requires = listOf(SkillRequirement("x")))))
        assertRefused("excludes unknown skill 'x'", skillSet(skill("a").copy(excludes = listOf("x"))))
    }

    @Test
    fun SkillSet_RefusesCyclesAndImpossibleRequirements() {
        val a = skill("a").copy(requires = listOf(SkillRequirement("b")))
        assertRefused("cycle", skillSet(a, skill("b", 1).copy(requires = listOf(SkillRequirement("a")))))
        assertRefused("cycle", skillSet(skill("a").copy(requires = listOf(SkillRequirement("a")))))
        assertRefused("requires rank 2", skillSet(a.copy(requires = listOf(SkillRequirement("b", 2))), skill("b", 1)))
        assertRefused("requires rank 0", skillSet(a.copy(requires = listOf(SkillRequirement("b", 0))), skill("b", 1)))
        assertRefused("excludes it", skillSet(a.copy(excludes = listOf("b")), skill("b", 1)))
        assertRefused("excludes it", skillSet(a, skill("b", 1).copy(excludes = listOf("a"))))
        assertRefused("excludes itself", skillSet(skill("a").copy(excludes = listOf("a"))))
    }

    @Test
    fun SkillSet_RefusesTwoSkillsInOneCellOfATree() {
        assertRefused("share column 0, row 0", skillSet(skill("a"), skill("b")))
        val trees = listOf(SkillTree("t", "t.name"), SkillTree("u", "u.name"))
        assertEquals(emptyList<String>(), SkillSet(trees, listOf(skill("a"), skill("b").copy(tree = "u"))).validate())
    }

    @Test
    fun SkillSet_RefusesNegativeAndNonFiniteNumbers() {
        assertRefused("negative column", skillSet(skill("a", -1)))
        assertRefused("max rank 0", skillSet(skill("a").copy(maxRank = 0)))
        assertRefused("negative cost", skillSet(skill("a").copy(cost = -1)))
        assertRefused("requires level 0", skillSet(skill("a").copy(requiresLevel = 0)))
        assertRefused("cooldown", skillSet(skill("a").copy(active = ActiveSkill(cooldown = -1f))))
        assertRefused("cooldown", skillSet(skill("a").copy(active = ActiveSkill(duration = Float.NaN))))
        val infinite = SkillModifier("s", StatOp.ADD, Float.POSITIVE_INFINITY)
        assertRefused("non-finite modifier", skillSet(skill("a").copy(modifiers = listOf(infinite))))
        assertRefused("last level", skillSet(levels = LevelCurve(maxLevel = 0)))
        assertRefused("first level", skillSet(levels = LevelCurve(baseXp = 0)))
        assertRefused("growth", skillSet(levels = LevelCurve(growth = Double.NaN)))
        assertRefused("negative points", skillSet(levels = LevelCurve(pointsPerLevel = -1)))
        assertRefused("starting points", skillSet(levels = LevelCurve(startingPoints = -1)))
    }

    @Test
    fun SkillSet_WarnsAboutOtherFilesAndTheCostStatWithoutRefusing() {
        val mana = listOf(SkillModifier("mana", StatOp.PERCENT_ADD, 0.1f))
        val set = skillSet(
            skill("a").copy(requiresQuests = listOf("q"), active = ActiveSkill(1f, "mana", 5f, 2f, mana)),
            skill("b", 1).copy(requiresLevel = 3),
        )
        assertEquals(emptyList<String>(), set.validate())
        assertEquals(
            listOf("Skill 'a' changes the stat 'mana' it costs", "Skill 'b' requires level 3, above the last one"),
            set.warnings(),
        )
        val checked = set.warnings(quests = emptySet(), stats = emptySet())
        assertTrue("Skill 'a' requires unknown quest 'q'" in checked)
        assertTrue("Skill 'a' uses unknown stat 'mana'" in checked)
        assertEquals(set.warnings(), set.warnings(hashSetOf("q"), hashSetOf("mana")))
    }
}
