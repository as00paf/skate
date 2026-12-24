package com.pafoid.skate.editor.ui.windows.project.skills

import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillRequirement
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SkillEditsTest {
    private fun skill(id: String, column: Int, vararg requires: String, tree: String = "body") =
        SkillDefinition(id, tree, id, id, column = column, requires = requires.map { SkillRequirement(it) })

    private val set = SkillSet(
        listOf(SkillTree("body", "Body"), SkillTree("mind", "Mind")),
        listOf(
            skill("a", 0), skill("b", 1, "a"), skill("c", 2, "b").copy(excludes = listOf("d")), skill("d", 3),
            skill("m", 0, "a", tree = "mind"),
        ),
    )

    private fun SkillSet.of(id: String) = skills.first { it.id == id }

    private fun assertValid(edited: SkillSet) = assertEquals(emptyList<String>(), edited.validate())

    @Test
    fun AddSkill_TakesTheFirstFreeCell_AndAFreeId() {
        val edited = SkillEdits.addSkill(SkillEdits.addSkill(set, "body"), "body")
        val cells = listOf("skill_1", "skill_2").map { edited.of(it).cell }
        assertEquals(listOf(SkillCell(0, 1), SkillCell(1, 1)), cells)
        assertValid(edited)
    }

    @Test
    fun Move_ToAnEmptyCell_AndOntoASkill_Swaps() {
        assertEquals(SkillCell(5, 2), SkillEdits.move(set, "a", SkillCell(5, 2)).of("a").cell)
        val swapped = SkillEdits.move(set, "a", SkillCell(2, 0))
        assertEquals(listOf(SkillCell(2, 0), SkillCell(0, 0)), listOf(swapped.of("a").cell, swapped.of("c").cell))
        assertValid(swapped)
        assertEquals(set, SkillEdits.move(set, "a", SkillCell(0, 0)))
    }

    @Test
    fun UpdateSkill_ANewId_IsFollowedByRequirementsAndExclusions() {
        val first = SkillEdits.updateSkill(set, "a", set.of("a").copy(id = "x"))
        val edited = SkillEdits.updateSkill(first, "d", set.of("d").copy(id = "y"))
        assertEquals("x", edited.of("b").requires.single().skill)
        assertEquals(listOf("y"), edited.of("c").excludes)
        assertValid(edited)
    }

    @Test
    fun UpdateSkill_AnotherTree_KeepsItsCellOnlyWhenFree() {
        val edited = SkillEdits.updateSkill(set, "a", set.of("a").copy(tree = "mind"))
        assertEquals(SkillCell(1, 0), edited.of("a").cell)
        assertEquals(SkillCell(0, 0), edited.of("m").cell)
        assertValid(edited)
    }

    @Test
    fun Remove_DropsWhatPointsAtIt() {
        assertValid(SkillEdits.removeSkill(set, "a"))
        val edited = SkillEdits.removeTree(set, "body")
        assertEquals(listOf("m"), edited.skills.map { it.id })
        assertValid(edited)
    }

    @Test
    fun UpdateTree_ANewId_IsFollowedByItsSkills() {
        assertValid(SkillEdits.updateTree(set, "body", SkillTree("legs", "Legs")))
    }

    @Test
    fun Requirable_LeavesOutCyclesExclusionsAndWhatIsAlreadyThere() {
        assertEquals(listOf("d"), SkillEdits.requirable(set, set.of("a")))
        assertEquals(listOf("a", "m"), SkillEdits.requirable(set, set.of("c")))
    }

    @Test
    fun Excludable_LeavesOutRequirementsBothWays() {
        assertEquals(listOf("d", "m"), SkillEdits.excludable(set, set.of("b")))
        assertEquals(listOf("a", "b", "m"), SkillEdits.excludable(set, set.of("d")))
    }

    @Test
    fun Grid_ADroppedNodeGoesToTheCellUnderItsMiddle() {
        val metrics = SkillGridMetrics(10f)
        assertEquals(SkillCell(2, 1), metrics.cellOfNode(metrics.x(2) + 20f, metrics.y(1) - 10f))
        assertEquals(SkillCell(0, 0), metrics.cellOfNode(-500f, -500f))
    }
}
