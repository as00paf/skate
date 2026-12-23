package com.pafoid.skate.engine.gameplay.skills

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkillTreeViewTest {
    private val service = SkillService().also {
        val feet = SkillDefinition("feet", "body", "feet.name", "feet.desc", maxRank = 2)
        val secret = SkillDefinition("secret", "body", "secret.name", "secret.desc", column = 1, hidden = true)
        val requires = listOf(SkillRequirement("feet"), SkillRequirement("secret"))
        val dash = SkillDefinition(
            "dash", "body", "dash.name", "dash.desc", row = 1, requires = requires, requiresAny = true,
            active = ActiveSkill(),
        )
        val other = SkillDefinition("other", "mind", "other.name", "other.desc")
        val trees = listOf(SkillTree("body", "body.name"), SkillTree("mind", "mind.name"))
        it.define(SkillSet(trees, listOf(feet, secret, dash, other), LevelCurve(startingPoints = 2)))
    }
    private val view = SkillTreeView(service)

    private fun node(id: String) = view.nodes("body").first { it.id == id }

    @Test
    fun SkillTreeView_ShowsStateRankAndRefusal() {
        assertEquals(SkillNodeState.AVAILABLE, node("feet").state)
        assertEquals(SkillNodeState.LOCKED, node("dash").state)
        assertEquals(SkillRefusal.LOCKED_BY_SKILL, node("dash").refusal)
        assertTrue(node("dash").active)

        service.unlock(DEFAULT_SKILL_PROFILE, "feet")
        assertEquals(SkillNodeState.UNLOCKED, node("feet").state)
        assertNull(node("feet").refusal)
        assertTrue(node("feet").refundable)
        assertEquals(1, view.points)

        service.unlock(DEFAULT_SKILL_PROFILE, "feet")
        assertEquals(SkillNodeState.MAXED, node("feet").state)
        assertEquals(2, node("feet").rank)
        assertEquals(SkillRefusal.POINTS, node("dash").refusal)
        assertFalse(node("dash").refundable)
    }

    @Test
    fun SkillTreeView_HidesAHiddenSkillAndItsLinksUntilItHasARank() {
        assertEquals(listOf("feet", "dash"), view.nodes("body").map { it.id })
        assertEquals(listOf("feet"), node("dash").links)
        service.grant(DEFAULT_SKILL_PROFILE, "secret")
        assertEquals(listOf("feet", "secret"), node("dash").links)
        assertEquals(listOf("other"), view.nodes("mind").map { it.id })
    }
}
