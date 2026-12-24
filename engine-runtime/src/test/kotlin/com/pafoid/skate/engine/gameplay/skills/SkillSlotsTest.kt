package com.pafoid.skate.engine.gameplay.skills

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SkillSlotsTest {
    private val lines = listOf("skill.slot1=dash", "broken", "jump = leap")

    @Test
    fun Parse_NeedsAnActionAndASkill() {
        assertEquals("jump" to "leap", SkillSlots.parse(" jump = leap "))
        assertNull(SkillSlots.parse("jump"))
        assertNull(SkillSlots.parse("jump="))
        assertNull(SkillSlots.parse("=leap"))
    }

    @Test
    fun Assign_ReplacesAddsAndEmptiesASlot_AndKeepsTheOtherLines() {
        assertEquals(listOf("skill.slot1=dash", "broken", "jump=focus"), SkillSlots.assign(lines, "jump", "focus"))
        assertEquals(lines + "skill.slot2=focus", SkillSlots.assign(lines, "skill.slot2", "focus"))
        assertEquals(listOf("broken", "jump = leap"), SkillSlots.assign(lines, "skill.slot1", null))
        assertEquals(lines, SkillSlots.assign(lines, "skill.slot2", null))
    }

    @Test
    fun Assign_LeavesOneLineForASlotListedTwice() {
        val twice = listOf("a=x", "b=y", "a=z")
        assertEquals(listOf("a=w", "b=y"), SkillSlots.assign(twice, "a", "w"))
        assertEquals(listOf("b=y"), SkillSlots.assign(twice, "a", null))
    }
}
