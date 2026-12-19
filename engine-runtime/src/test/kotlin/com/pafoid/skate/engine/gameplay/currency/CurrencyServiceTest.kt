package com.pafoid.skate.engine.gameplay.currency

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.events.Event
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CurrencyServiceTest {
    private val events = mutableListOf<Event>()
    private val warnings = mutableListOf<String>()
    private val set = CurrencySet(
        listOf(
            CurrencyDefinition("coin", "c.coin", initial = 10, max = 100),
            CurrencyDefinition("gem", "c.gem"),
            CurrencyDefinition("combo", "c.combo", initial = 5, persistent = false),
        ),
    )

    private fun service() = CurrencyService({ events += it }, { warnings += it }).also { it.define(set) }

    @Test
    fun Currency_StartsAtInitialAndAddClampsToMax() {
        val service = service()
        assertEquals(10, service.balance("coin"))
        assertEquals(90, service.add("coin", 500))
        assertEquals(100, service.balance("coin"))
        assertEquals(CurrencyChanged("coin", 10, 100, 90, ""), events.single())
    }

    @Test
    fun Currency_SpendIsAtomicAndNeverGoesUnderMin() {
        val service = service()
        assertFalse(service.spend(mapOf("coin" to 5L, "gem" to 1L)))
        assertEquals(10, service.balance("coin"))
        assertTrue(events.any { it is CurrencySpendFailed && it.currency == "gem" })
        service.add("gem", 3)
        assertTrue(service.spend(mapOf("coin" to 5L, "gem" to 3L)))
        assertEquals(5, service.balance("coin"))
        assertEquals(0, service.balance("gem"))
    }

    @Test
    fun Currency_UnknownIdsWarnOnceAndAreIgnored() {
        val service = service()
        assertEquals(0, service.add("nope", 5))
        assertFalse(service.spend("nope", 1))
        assertEquals(1, warnings.size)
    }

    @Test
    fun Currency_InvalidSetIsIgnored() {
        val service = CurrencyService(warn = { warnings += it })
        service.define(CurrencySet(listOf(CurrencyDefinition("a", "k", initial = 5, max = 1))))
        assertTrue(service.all.isEmpty())
        assertEquals(1, warnings.size)
    }

    @Test
    fun Currency_SaveRoundTripSkipsNonPersistentAndClampsToChangedDefinitions() {
        val service = service()
        service.add("coin", 40)
        service.add("combo", 7)
        val save = SaveGame().also(service::write)
        val changed = CurrencySet(listOf(CurrencyDefinition("coin", "c", max = 30), set.currencies[2]))
        val loaded = CurrencyService().also { it.define(changed) }
        loaded.read(save)
        assertEquals(30, loaded.balance("coin"))
        assertEquals(5, loaded.balance("combo"))
        assertEquals(0, loaded.balance("gem"))
    }

    @Test
    fun Currency_MissingSectionLoadsInitialBalances() {
        val service = service()
        service.add("coin", 40)
        service.read(SaveGame())
        assertEquals(10, service.balance("coin"))
    }

    @Test
    fun Currency_SetClampsAndResetRestoresInitial() {
        val service = service()
        assertEquals(100, service.set("coin", 9999))
        service.reset()
        assertEquals(10, service.balance("coin"))
    }
}
