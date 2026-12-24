package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.events.Event
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val P1 = DEFAULT_SKILL_PROFILE

class SkillServiceTest {
    private val events = mutableListOf<Event>()
    private val warnings = mutableListOf<String>()
    private val quests = mutableSetOf<String>()
    private val feet = skill("feet", 0).copy(maxRank = 3)
    private val dash = skill("dash", 1).copy(
        cost = 2,
        requires = listOf(SkillRequirement("feet", 2)),
        excludes = listOf("focus"),
        active = ActiveSkill(cooldown = 3f),
    )
    private val focus = skill("focus", 2)
    private val set = SkillSet(
        listOf(SkillTree("body", "body"), SkillTree("mind", "mind")),
        listOf(
            feet,
            dash,
            focus,
            skill("veteran", 3).copy(requiresLevel = 2),
            skill("hero", 4).copy(requiresQuests = listOf("rescue")),
            skill("link", 0).copy(tree = "mind", requires = listOf(SkillRequirement("feet"))),
        ),
        LevelCurve(maxLevel = 4, baseXp = 100, growth = 2.0, pointsPerLevel = 2),
    )

    private fun skill(id: String, column: Int) = SkillDefinition(id, "body", "$id.name", "$id.desc", column = column)

    private fun service(points: Int = 0, set: SkillSet = this.set) =
        SkillService({ events += it }, { warnings += it }, { it in quests }).also {
            it.define(set)
            it.addPoints(P1, points)
        }

    private fun SkillService.rank(skill: String) = progress(P1).rank(skill)

    private fun SkillService.points() = progress(P1).points

    @Test
    fun Skills_UnlockSpendsPointsAndAddsOneRank() {
        val service = service(points = 4)
        repeat(2) { assertTrue(service.unlock(P1, "feet")) }
        assertTrue(service.unlock(P1, "dash"))
        assertEquals(0, service.points())
        assertEquals(mapOf("feet" to 2, "dash" to 1), service.progress(P1).ranks)
        assertEquals(
            listOf(SkillUnlocked(P1, feet, 1), SkillUnlocked(P1, feet, 2), SkillUnlocked(P1, dash, 1)),
            events,
        )
    }

    @Test
    fun Skills_EachRefusalReasonIsReportedAndChangesNothing() {
        val service = service(points = 10)
        service.grant(P1, "focus")
        events.clear()
        fun assertRefused(reason: SkillRefusal, skill: String) {
            val ranks = service.progress(P1).ranks
            val points = service.points()
            assertEquals(reason, service.canUnlock(P1, skill))
            assertFalse(service.unlock(P1, skill))
            assertEquals(ranks, service.progress(P1).ranks)
            assertEquals(points, service.points())
        }
        assertRefused(SkillRefusal.UNKNOWN, "nope")
        assertRefused(SkillRefusal.MAX_RANK, "focus")
        assertRefused(SkillRefusal.EXCLUDED, "dash")
        assertRefused(SkillRefusal.LOCKED_BY_SKILL, "link")
        assertRefused(SkillRefusal.LEVEL, "veteran")
        assertRefused(SkillRefusal.QUEST, "hero")
        assertEquals(emptyList<Event>(), events)
        assertEquals(listOf("Unknown skill 'nope'"), warnings)

        quests += "rescue"
        assertNull(service.canUnlock(P1, "hero"))
        assertEquals(SkillRefusal.POINTS, service().canUnlock(P1, "feet"))
    }

    @Test
    fun Skills_ExclusionWorksFromBothSides() {
        val service = service(points = 10)
        repeat(2) { service.unlock(P1, "feet") }
        assertNull(service.canUnlock(P1, "dash"))
        service.unlock(P1, "dash")
        assertEquals(SkillRefusal.EXCLUDED, service.canUnlock(P1, "focus"))
    }

    @Test
    fun Skills_RequirementNeedsTheRankAndRequiresAnyNeedsOne() {
        val service = service(points = 10)
        service.unlock(P1, "feet")
        assertEquals(SkillRefusal.LOCKED_BY_SKILL, service.canUnlock(P1, "dash"))

        val requires = listOf(SkillRequirement("feet"), SkillRequirement("focus"))
        val any = skill("any", 5).copy(requires = requires, requiresAny = true)
        val all = skill("all", 6).copy(requires = requires)
        val either = service(10, set.copy(skills = set.skills + any + all))
        assertEquals(SkillRefusal.LOCKED_BY_SKILL, either.canUnlock(P1, "any"))
        either.unlock(P1, "focus")
        assertNull(either.canUnlock(P1, "any"))
        assertEquals(SkillRefusal.LOCKED_BY_SKILL, either.canUnlock(P1, "all"))
    }

    @Test
    fun Skills_XpPassesSeveralLevelsAndStopsAtTheLast() {
        val service = service()
        val progress = service.progress(P1)
        service.addXp(P1, 350)
        assertEquals(3, progress.level)
        assertEquals(50, progress.xp)
        assertEquals(350, progress.xpToNext)
        assertEquals(4, progress.points)
        assertEquals(listOf(SkillXpGained(P1, 350), SkillLevelUp(P1, 2, 2), SkillLevelUp(P1, 3, 2)), events)

        events.clear()
        service.addXp(P1, Long.MAX_VALUE)
        service.addXp(P1, 10)
        service.addXp(P1, -10)
        assertEquals(4, progress.level)
        assertEquals(0, progress.xpToNext)
        assertEquals(listOf(SkillXpGained(P1, 350), SkillLevelUp(P1, 4, 2)), events)
    }

    @Test
    fun Skills_WithoutLevelsPointsAreGivenDirectly() {
        val service = service(set = set.copy(levels = LevelCurve(startingPoints = 3)))
        service.addXp(P1, 1000)
        assertEquals(1, service.progress(P1).level)
        assertEquals(3, service.points())
        service.addPoints(P1, 2)
        service.addPoints(P1, -4)
        assertEquals(5, service.points())
    }

    @Test
    fun Skills_RefundReturnsTheLastRankUnlessAnotherSkillNeedsIt() {
        val service = service(points = 5)
        repeat(3) { service.unlock(P1, "feet") }
        service.unlock(P1, "dash")
        events.clear()
        assertTrue(service.refund(P1, "feet"))
        assertFalse(service.canRefund(P1, "feet"))
        assertFalse(service.refund(P1, "feet"))
        assertTrue(service.refund(P1, "dash"))
        assertTrue(service.refund(P1, "feet"))
        assertEquals(1, service.rank("feet"))
        assertEquals(4, service.points())
        assertFalse(service.refund(P1, "dash"))
        assertEquals(
            listOf(SkillRefunded(P1, feet, 2, 1), SkillRefunded(P1, dash, 0, 2), SkillRefunded(P1, feet, 1, 1)),
            events,
        )
    }

    @Test
    fun Skills_AGrantIsFreeSkipsTheChecksAndIsNeverRefunded() {
        val service = service()
        assertTrue(service.grant(P1, "dash"))
        assertFalse(service.grant(P1, "dash"))
        assertFalse(service.canRefund(P1, "dash"))
        assertFalse(service.refund(P1, "dash"))
        assertFalse(service.respec(P1))
        assertEquals(1, service.rank("dash"))
        assertEquals(0, service.points())
        service.reset(P1)
        assertEquals(0, service.rank("dash"))
    }

    @Test
    fun Skills_ARefundTakesTheBoughtRankEvenWhenAGrantCameLater() {
        val service = service(points = 1)
        service.unlock(P1, "feet")
        service.grant(P1, "feet")
        events.clear()
        assertTrue(service.refund(P1, "feet"))
        assertFalse(service.refund(P1, "feet"))
        assertEquals(1, service.rank("feet"))
        assertEquals(1, service.points())
        assertEquals(listOf<Event>(SkillRefunded(P1, feet, 1, 1)), events)
    }

    @Test
    fun Skills_AnUnmetRequirementHoldsNoRank() {
        val service = service(points = 1)
        service.grant(P1, "dash")
        service.unlock(P1, "feet")
        assertTrue(service.refund(P1, "feet"), "dash never had its requirement met, so it does not hold feet")
    }

    @Test
    fun Skills_RequirementsCountTheGrantedRanksThatRemain() {
        val service = service(points = 2)
        service.unlock(P1, "feet")
        service.unlock(P1, "link")
        assertFalse(service.respec(P1, "body"))
        service.grant(P1, "feet")
        assertTrue(service.respec(P1, "body"))
        assertEquals(mapOf("feet" to 1, "link" to 1), service.progress(P1).ranks)
        assertEquals(1, service.points())
    }

    @Test
    fun Skills_FreeSkillsAreBoughtAndStayApartFromGrantsInASave() {
        val free = set.copy(skills = listOf(feet.copy(cost = 0), focus.copy(cost = 0)))
        val service = service(set = free)
        service.unlock(P1, "feet")
        service.grant(P1, "feet")
        service.grant(P1, "focus")
        val save = SaveGame().also(service::write)

        val loaded = service(set = free)
        loaded.read(save)
        assertEquals(1, loaded.progress(P1).boughtRanks("feet"))
        assertEquals(1, loaded.progress(P1).grantedRanks("feet"))
        assertFalse(loaded.refund(P1, "focus"))
        assertTrue(loaded.respec(P1))
        assertFalse(loaded.respec(P1))
        assertEquals(mapOf("feet" to 1, "focus" to 1), loaded.progress(P1).ranks)
    }

    @Test
    fun Skills_ALowerMaxRankDropsBoughtRanksBeforeGrantedOnes() {
        val service = service(points = 2)
        service.grant(P1, "feet")
        repeat(2) { service.unlock(P1, "feet") }
        val save = SaveGame().also(service::write)
        val loaded = service(set = set.copy(skills = listOf(feet.copy(maxRank = 1))))
        loaded.read(save)
        assertEquals(1, loaded.progress(P1).grantedRanks("feet"))
        assertEquals(1, loaded.rank("feet"))
        assertEquals(2, loaded.points())
    }

    @Test
    fun Skills_RespecClearsATreeUnlessAnotherTreeNeedsIt() {
        val service = service(points = 6)
        repeat(2) { service.unlock(P1, "feet") }
        service.unlock(P1, "dash")
        service.unlock(P1, "link")
        assertFalse(service.respec(P1, "body"))
        assertEquals(2, service.rank("feet"))
        assertTrue(service.respec(P1, "mind"))
        assertEquals(2, service.points())
        assertTrue(service.respec(P1, "body"))
        assertEquals(6, service.points())
        assertFalse(service.respec(P1, "body"))
        assertFalse(service.respec(P1, "nope"))
        assertEquals(listOf("Unknown skill tree 'nope'"), warnings)
    }

    @Test
    fun Skills_RespecOfEveryTreeKeepsGrantedRanksAndReturnsWhatWasPaid() {
        val service = service(points = 3)
        service.grant(P1, "feet")
        service.unlock(P1, "feet")
        service.unlock(P1, "link")
        events.clear()
        assertTrue(service.respec(P1))
        assertEquals(mapOf("feet" to 1), service.progress(P1).ranks)
        assertEquals(3, service.points())
        val link = requireNotNull(service.definition("link"))
        assertEquals(listOf<Event>(SkillRefunded(P1, feet, 1, 1), SkillRefunded(P1, link, 0, 1)), events)
    }

    @Test
    fun Skills_AGameCanTurnRefundsOff() {
        val service = service(points = 1, set = set.copy(refunds = false))
        service.unlock(P1, "feet")
        assertFalse(service.refund(P1, "feet"))
        assertFalse(service.respec(P1))
        assertEquals(1, service.rank("feet"))
    }

    @Test
    fun Skills_CooldownsCountDownAndAnnounceTheEndOnce() {
        val service = service()
        service.startCooldown(P1, "dash")
        service.startCooldown(P1, "feet")
        service.update(1f)
        assertEquals(2f, service.progress(P1).cooldown("dash"))
        assertEquals(0f, service.progress(P1).cooldown("feet"))
        repeat(2) { service.update(2f) }
        assertEquals(0f, service.progress(P1).cooldown("dash"))
        assertEquals(listOf(SkillReady(P1, dash)), events)
    }

    @Test
    fun Skills_ProfilesAreSeparateAndResetAlone() {
        val service = service(points = 1)
        service.addPoints("p2", 1)
        service.unlock(P1, "feet")
        service.unlock("p2", "focus")
        service.reset(P1)
        assertEquals(0, service.rank("feet"))
        assertEquals(0, service.points())
        assertEquals(1, service.progress("p2").rank("focus"))
    }

    @Test
    fun Slots_ARefundOrRespecEmptiesTheSlotOfASkillWithoutARankLeft() {
        val component = SkillsComponent(slots = mutableListOf("a=focus", "b=focus"))
        val service = service(points = 9)
        val slots = { component.slotSkills(service.progress(P1)) }
        repeat(3) { service.unlock(P1, "feet") }
        service.unlock(P1, "dash")
        service.setSlot(P1, "a", "dash")
        service.setSlot(P1, "c", "feet")
        service.refund(P1, "feet")
        assertEquals(mapOf("a" to "dash", "b" to "focus", "c" to "feet"), slots(), "feet has ranks left")
        service.refund(P1, "dash")
        assertEquals(mapOf("b" to "focus", "c" to "feet"), slots(), "the default does not come back")
        service.respec(P1)
        assertEquals(mapOf("b" to "focus"), slots())

        val save = SaveGame().also(service::write)
        val loaded = service().apply { read(save) }
        assertEquals(mapOf("b" to "focus"), component.slotSkills(loaded.progress(P1)))
        loaded.reset(P1)
        assertEquals(mapOf("a" to "focus", "b" to "focus"), component.slotSkills(loaded.progress(P1)))
    }

    @Test
    fun Slots_AResetSlotGoesBackToTheDefault_AndAnEmptiedOneStaysEmpty() {
        val component = SkillsComponent(slots = mutableListOf("a=focus", "b=focus"))
        val service = service()
        service.setSlot(P1, "a", null)
        service.setSlot(P1, "b", "dash")
        assertEquals(mapOf("b" to "dash"), component.slotSkills(service.progress(P1)))
        service.resetSlot(P1, "b")
        assertEquals(mapOf("b" to "focus"), component.slotSkills(service.progress(P1)))
        service.resetSlot(P1, "a")
        assertEquals(emptyMap<String, String>(), service.progress(P1).slots)
    }

    @Test
    fun Skills_SaveRoundTripKeepsEveryProfile() {
        val service = service(points = 5)
        service.addXp(P1, 150)
        repeat(2) { service.unlock(P1, "feet") }
        service.unlock(P1, "dash")
        service.setSlot(P1, "skill.slot1", "dash")
        service.startCooldown(P1, "dash")
        service.grant("p2", "focus")
        val save = SaveGame().also(service::write)

        val loaded = service(points = 9)
        val progress = loaded.progress(P1)
        loaded.unlock(P1, "focus")
        events.clear()
        loaded.read(save)
        assertEquals(2, progress.level)
        assertEquals(50, progress.xp)
        assertEquals(3, progress.points)
        assertEquals(mapOf("feet" to 2, "dash" to 1), progress.ranks)
        assertEquals(mapOf("skill.slot1" to "dash"), progress.slots)
        assertEquals(3f, progress.cooldown("dash"))
        assertEquals(1, loaded.progress("p2").rank("focus"))
        assertEquals(emptyList<Event>(), events)
        assertFalse(loaded.refund("p2", "focus"))
    }

    @Test
    fun Skills_LoadDropsUnknownSkillsAndReturnsTheirPoints() {
        val service = service(points = 5)
        repeat(3) { service.unlock(P1, "feet") }
        service.unlock(P1, "dash")
        service.setSlot(P1, "skill.slot1", "dash")
        service.startCooldown(P1, "dash")
        val save = SaveGame().also(service::write)

        val fewer = service(set = set.copy(skills = listOf(feet.copy(maxRank = 1, cost = 7), focus)))
        fewer.read(save)
        assertEquals(mapOf("feet" to 1), fewer.progress(P1).ranks)
        assertEquals(4, fewer.points())
        assertEquals(emptyMap<String, String>(), fewer.progress(P1).slots)
        assertEquals(0f, fewer.progress(P1).cooldown("dash"))
    }

    @Test
    fun Skills_LoadKeepsASkillWhoseRequirementsNoLongerHold() {
        val service = service(points = 1)
        service.unlock(P1, "focus")
        val save = SaveGame().also(service::write)
        val stricter = focus.copy(requires = listOf(SkillRequirement("feet")), requiresLevel = 3)
        val loaded = service(set = set.copy(skills = listOf(feet, stricter)))
        loaded.read(save)
        assertEquals(1, loaded.rank("focus"))
    }

    @Test
    fun Skills_AMissingOrUnreadableSectionLoadsAsNoProgress() {
        val service = service(points = 1)
        service.unlock(P1, "feet")
        val whole = SaveGame().also(service::write)
        service.read(SaveGame())
        assertEquals(0, service.rank("feet"))
        assertEquals(emptyList<String>(), warnings)

        val bytes = requireNotNull(whole[SkillService.SECTION])
        service.read(SaveGame(mapOf(SkillService.SECTION to bytes.copyOf(bytes.size - 6))))
        assertEquals(0, service.rank("feet"))
        assertEquals(1, service.progress(P1).level)
        assertTrue(warnings.single().startsWith("The save's skills are unreadable"))
    }

    @Test
    fun Skills_AnInvalidSetIsIgnoredWithItsReasons() {
        val service = service(set = SkillSet(skills = listOf(feet)))
        assertEquals(SkillSet(), service.set)
        assertTrue("unknown tree 'body'" in warnings.single())
        assertEquals(SkillRefusal.UNKNOWN, service.canUnlock(P1, "feet"))
    }
}
