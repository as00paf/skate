package com.pafoid.skate.engine.gameplay.stats

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.systems.StatsSystem
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StatsComponentTest {
    private fun hero(): Pair<Scene, StatsComponent> {
        val scene = Scene()
        val go = GameObject("Hero")
        go.addComponent(
            StatsComponent(
                mutableListOf(
                    "strength = 4",
                    "damage = strength * 2",
                ),
            ),
        )
        scene.addChild(go)
        return scene to go.requireComponent<StatsComponent>()
    }

    @Test
    fun StatEntry_ParsesBoundsAndRejectsGarbage() {
        assertEquals(StatEntry("health", 100f, 0f, 100f), StatEntry.parse("health = 100 : 0 : 100"))
        assertEquals(StatEntry("speed", 5f, Float.NEGATIVE_INFINITY, 9f), StatEntry.parse("speed=5::9"))
        assertEquals(null, StatEntry.parse("speed"))
        assertEquals(null, StatEntry.parse("speed=fast"))
        assertEquals(null, StatEntry.parse("speed=5:9:1"))
    }

    @Test
    fun StatsComponent_BuildsDerivedStatsFromDefinitions() {
        val (_, stats) = hero()
        assertEquals(8f, stats.set.value("damage"))
    }

    @Test
    fun StatsComponent_EditedLinesRebuildTheLiveStats() {
        val stats = StatsComponent()
        assertEquals(emptySet<String>(), stats.set.names)
        stats.stats += "health=100:0:100"
        assertEquals(100f, stats.set.value("health"))
        stats.set.addModifier(StatModifier("health", StatOp.ADD, -30f))
        assertEquals(70f, stats.set.value("health"))
        stats.stats[0] = "health=100:5:0"
        assertEquals(emptySet<String>(), stats.set.names)
    }

    @Test
    fun StatsSystem_ExpiresTimedModifiersAndPublishesChange() {
        val (scene, stats) = hero()
        val events = EventSystem()
        val changes = ArrayList<StatChanged>()
        events.subscribe<StatChanged> { changes += it }
        val system = StatsSystem(events).also { it.init(scene) }
        system.update(0f)
        stats.set.addModifier(StatModifier("strength", StatOp.ADD, 1f, duration = 1f))
        system.update(1.5f)
        assertEquals(4f, stats.set.value("strength"))
        assertEquals(listOf(4f to 5f, 5f to 4f), changes.filter { it.stat == "strength" }.map { it.old to it.new })
    }

    @Test
    fun StatsSaves_RestoresBaseValuesAndTimedModifiers() {
        val (scene, stats) = hero()
        stats.set.setBase("strength", 6f)
        stats.set.addModifier(StatModifier("strength", StatOp.ADD, 2f, duration = 10f))
        val save = SaveGame()
        val saves = StatsSaves({ scene })
        saves.write(save)

        stats.set.setBase("strength", 1f)
        stats.set.clearTimedModifiers()
        saves.read(save)
        assertEquals(8f, stats.set.value("strength"))
        assertEquals(16f, stats.set.value("damage"))
    }
}
