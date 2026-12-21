package com.pafoid.skate.engine.gameplay.achievements

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.events.Event
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AchievementServiceTest {
    private val events = mutableListOf<Event>()
    private val warnings = mutableListOf<String>()
    private val set = AchievementSet(
        listOf(
            AchievementDefinition("first", "a.first", "a.first.d"),
            AchievementDefinition("stars", "a.stars", "a.stars.d", goal = 3, stat = "stars"),
        ),
    )

    private fun service() = AchievementService({ events += it }, { 42L }, { warnings += it }).also { it.define(set) }

    @Test
    fun Achievements_UnlockPublishesOnce() {
        val service = service()
        service.unlock("first")
        service.unlock("first")
        service.report("first")
        assertTrue(service.isUnlocked("first"))
        assertEquals(1, events.count { it is AchievementUnlocked })
        assertEquals(42L, service.unlockedAt["first"])
    }

    @Test
    fun Achievements_ReportAccumulatesAndClampsToGoal() {
        val service = service()
        service.report("stars", 2)
        assertFalse(service.isUnlocked("stars"))
        service.report("stars", 5)
        assertEquals(3, service.progress("stars"))
        assertTrue(service.isUnlocked("stars"))
    }

    @Test
    fun Achievements_StatFeedsLinkedAchievement() {
        val service = service()
        repeat(3) { service.addStat("stars") }
        assertTrue(service.isUnlocked("stars"))
    }

    @Test
    fun Achievements_UnknownIdWarnsOnce() {
        val service = service()
        service.report("nope")
        service.unlock("nope")
        assertEquals(1, warnings.size)
        assertTrue(events.isEmpty())
    }

    @Test
    fun Achievements_SaveRoundTripKeepsProgressAndDropsRemovedIds() {
        val service = service()
        service.report("stars", 2)
        service.unlock("first")
        val save = SaveGame().also(service::write)

        val loaded = service()
        loaded.read(save)
        assertEquals(2, loaded.progress("stars"))
        assertTrue(loaded.isUnlocked("first"))

        val fewer = AchievementService().also { it.define(AchievementSet(listOf(set.achievements[0]))) }
        fewer.read(save)
        assertEquals(0, fewer.progress("stars"))
        assertTrue(fewer.isUnlocked("first"))
    }

    @Test
    fun Achievements_MissingSectionLoadsEmptyAndResetsProgress() {
        val service = service()
        service.unlock("first")
        service.read(SaveGame())
        assertFalse(service.isUnlocked("first"))
        assertNull(service.unlockedAt["first"])
    }

    @Test
    fun Achievements_InvalidSetIsRejected() {
        val service = AchievementService(warn = { warnings += it })
        service.define(AchievementSet(listOf(set.achievements[0], set.achievements[0])))
        assertTrue(service.all.isEmpty())
        assertEquals(1, warnings.size)
    }

    @Test
    fun Achievements_SetRoundTripsThroughJson() {
        assertEquals(set, AchievementSet.decode(set.encode()))
    }
}
