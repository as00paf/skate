package com.pafoid.skate.engine.gameplay.stats

import com.pafoid.skate.engine.events.Event
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class StatSetTest {
    private val events = ArrayList<Event>()
    private val stats = StatSet(publish = { events.add(it) })

    @Test
    fun StatSet_AppliesAddThenPercentThenMultiply() {
        stats.define("speed", base = 10f)
        stats.addModifier(StatModifier("speed", StatOp.ADD, 5f))
        stats.addModifier(StatModifier("speed", StatOp.PERCENT_ADD, 0.5f))
        stats.addModifier(StatModifier("speed", StatOp.MULTIPLY, 2f))
        assertEquals(45f, stats.value("speed"), 1e-4f)
    }

    @Test
    fun StatSet_ClampsToRange() {
        stats.define("health", base = 100f, min = 0f, max = 100f)
        stats.setBase("health", -5f)
        assertEquals(0f, stats.value("health"))
    }

    @Test
    fun StatSet_TimedModifierExpires() {
        stats.define("speed", base = 10f)
        stats.addModifier(StatModifier("speed", StatOp.ADD, 5f, duration = 1f))
        stats.update(0.5f)
        assertEquals(15f, stats.value("speed"))
        stats.update(0.6f)
        assertEquals(10f, stats.value("speed"))
    }

    @Test
    fun StatSet_StacksUpToMaxThenRefreshes() {
        stats.define("strength", base = 1f)
        val buff = StatModifier("strength", StatOp.ADD, 1f, duration = 1f, stackKey = "rage", maxStacks = 2)
        repeat(3) { stats.addModifier(buff) }
        assertEquals(3f, stats.value("strength"))
        stats.update(0.9f)
        stats.addModifier(buff)
        stats.update(0.9f)
        assertEquals(3f, stats.value("strength"))
    }

    @Test
    fun StatSet_RemoveBySource() {
        stats.define("speed", base = 10f)
        stats.addModifier(StatModifier("speed", StatOp.ADD, 5f, source = "pad"))
        assertEquals(1, stats.removeBySource("pad"))
        assertEquals(10f, stats.value("speed"))
    }

    @Test
    fun StatSet_DerivedStatFollowsDependencies() {
        stats.define("strength", base = 4f)
        stats.define("damage", derive = { it.value("strength") * 2f })
        assertEquals(8f, stats.value("damage"))
        stats.setBase("strength", 5f)
        assertEquals(10f, stats.value("damage"))
    }

    @Test
    fun StatSet_RejectsDerivedCycle() {
        stats.define("a", derive = { it.value("b") })
        assertThrows(IllegalArgumentException::class.java) { stats.define("b", derive = { it.value("a") }) }
    }

    @Test
    fun StatSet_PublishesOnlyOnChange() {
        stats.define("speed", base = 10f, max = 10f)
        stats.addModifier(StatModifier("speed", StatOp.ADD, 5f))
        assertEquals(0, events.size)
        stats.setBase("speed", 4f)
        assertEquals(StatChanged(null, "speed", 10f, 9f), events.single())
    }
}
