package com.pafoid.skate.editor.capture

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StreamingSettlerTest {
    /** A streamed terrain whose state the next [onUpdate] step changes. */
    private class FakeTerrain(
        override val name: String = "Terrain",
        override var loading: Int = 0,
        override var queued: Int = 0,
        override var version: Long = 0,
        override var overviewReady: Boolean = true,
        override var macroReady: Boolean = true,
    ) : StreamingSettler.Terrain

    private class Harness(
        val terrains: List<FakeTerrain>,
        val onUpdate: (Int) -> Unit = {},
        val onSleep: (Int) -> Unit = {},
    ) {
        var updates = 0
        var renders = 0
        var sleeps = 0
        var now = 0L

        val settler = StreamingSettler(
            terrains = { terrains },
            // An update takes 1 ms of the fake clock
            update = { now += 1_000_000; onUpdate(updates++) },
            render = { renders++ },
            timeoutNanos = 1_000_000_000L,
            clock = { now },
            sleep = { ms -> now += ms * 1_000_000; onSleep(sleeps++) },
        )
    }

    @Test
    fun NoStreamedTerrain_SettlesAtOnce_WithoutUpdating() {
        val h = Harness(emptyList())
        assertEquals(StreamingSettler.Outcome.Settled(changed = false), h.settler.settle())
        assertEquals(0, h.updates)
    }

    @Test
    fun AlreadySettled_OneUpdate_NothingChanged_NoRender() {
        val h = Harness(listOf(FakeTerrain()))
        assertEquals(StreamingSettler.Outcome.Settled(changed = false), h.settler.settle())
        assertEquals(1, h.updates)
        assertEquals(0, h.renders)
    }

    @Test
    fun LoadsInFlight_KeepsUpdating_UntilTheyLandAndNothingMoves() {
        val t = FakeTerrain(loading = 2, queued = 3)
        // Loads land one update at a time; each landing puts a chunk (version bump)
        val h = Harness(listOf(t), onUpdate = { _ ->
            if (t.loading > 0) { t.loading--; t.version++ } else if (t.queued > 0) { t.queued--; t.loading++ }
        })
        assertEquals(StreamingSettler.Outcome.Settled(changed = true), h.settler.settle())
        assertEquals(0, t.loading)
        assertEquals(0, t.queued)
        assertTrue(h.updates > 5, "${h.updates} updates")
    }

    @Test
    fun ChunkSetStillChanging_WithNothingLoading_IsNotSettled() {
        // Capped evictions: three more updates remove chunks with nothing loading or queued
        val t = FakeTerrain()
        val h = Harness(listOf(t), onUpdate = { n -> if (n < 3) t.version++ })
        assertEquals(StreamingSettler.Outcome.Settled(changed = true), h.settler.settle())
        assertEquals(4, h.updates)
        // No wait between updates that changed something
        assertEquals(0, h.sleeps)
    }

    @Test
    fun WorkersSlow_SleepsBetweenUpdatesThatChangeNothing() {
        val t = FakeTerrain(loading = 1)
        var landed = false
        // The load finishes during the third wait; the next update picks it up
        val h = Harness(
            listOf(t),
            onUpdate = {
                if (landed && t.loading > 0) {
                    t.loading = 0
                    t.version++
                }
            },
            onSleep = { n -> if (n == 2) landed = true },
        )
        assertEquals(StreamingSettler.Outcome.Settled(changed = true), h.settler.settle())
        assertEquals(3, h.sleeps)
    }

    @Test
    fun OverviewNotBuilt_Waits() {
        val t = FakeTerrain(overviewReady = false, macroReady = false)
        val h = Harness(listOf(t), onSleep = { n ->
            if (n == 1) t.overviewReady = true
            if (n == 3) t.macroReady = true
        })
        assertEquals(StreamingSettler.Outcome.Settled(changed = true), h.settler.settle())
        assertEquals(1, h.renders)
    }

    @Test
    fun MacroMissing_RendersOnceToStartTheBake_ThenWaitsForIt() {
        val t = FakeTerrain(macroReady = false)
        val h = Harness(listOf(t), onSleep = { n -> if (n == 4) t.macroReady = true })
        assertEquals(StreamingSettler.Outcome.Settled(changed = true), h.settler.settle())
        assertEquals(1, h.renders)
        assertEquals(1, h.updates)
    }

    @Test
    fun ChunksNeverStopChanging_TimesOut_NamingEveryTerrain() {
        val t = FakeTerrain()
        val h = Harness(listOf(t), onUpdate = { t.version++ })
        assertEquals(StreamingSettler.Outcome.TimedOut("Terrain: chunks still changing"), h.settler.settle())
    }

    @Test
    fun NeverSettles_TimesOut_NamingWhatWasPending() {
        val h = Harness(listOf(FakeTerrain("Island", loading = 2, queued = 7), FakeTerrain("Lake")))
        val outcome = h.settler.settle()
        assertEquals(StreamingSettler.Outcome.TimedOut("Island: 2 loading, 7 queued"), outcome)
        assertTrue(h.now >= h.settler.timeoutNanos)
    }

    @Test
    fun MacroNeverBaked_TimesOut() {
        val h = Harness(listOf(FakeTerrain(macroReady = false)))
        assertEquals(StreamingSettler.Outcome.TimedOut("Terrain: far-field colours not baked"), h.settler.settle())
        assertEquals(1, h.renders)
    }

    @Test
    fun StreamedTerrains_SkipsDisabledAndUnbuiltOnes() {
        val scene = Scene("s")
        // Never built: no layout, not streamed
        scene.children += GameObject("Plain").addComponent(TerrainComponent())
        val nested = GameObject("Parent").apply { children += GameObject("Child").addComponent(TerrainComponent()) }
        scene.children += nested
        assertEquals(emptyList<TerrainComponent>(), StreamingSettler.streamedTerrains(scene))
    }

    @Test
    fun TimeoutMessage_NamesFrameSecondsAndDetail() {
        assertEquals(
            "Terrain streaming did not settle within 30 s after frame 12 (Island: 2 loading): " +
                "this and later shots may differ from run to run",
            GlRenderHost.timeoutMessage(12, StreamingSettler.DEFAULT_TIMEOUT_NANOS, "Island: 2 loading"),
        )
    }
}
