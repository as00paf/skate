package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.streaming.StreamingRings
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture

/** The first simulated frame waits for the spawn area behind the loading screen. */
class SpawnLoadingSystemTest {

    /** Stands for physics and gameplay: does not run while paused. */
    private class Simulation(val onFirstFrame: () -> Unit = {}) : System() {
        override val runsInEditMode get() = true
        var frames = 0
        override fun update(dt: Float) { if (frames++ == 0) onFirstFrame() }
    }

    private var playing = false
    private var now = 0L
    private var future: CompletableFuture<Unit>? = CompletableFuture()
    private var prefetches = 0
    private val reports = mutableListOf<String>()
    private var scriptsReady = true
    private var splash = false
    private val manager = SystemManager()
    private val sim = Simulation()
    private val loading = SpawnLoadingSystem(
        playing = { playing },
        setFrozen = { manager.paused = it },
        prefetch = { prefetches++; future },
        loadScripts = { scriptsReady },
        timer = LoadingTimer(showDelayNanos = 100, timeoutNanos = 10_000, scriptTimeoutNanos = 50_000) { now },
        report = { reports += it },
    ).also { it.splashShowing = { splash } }
    private val scene = Scene("Level")

    private fun start() {
        listOf(sim, loading).forEach { manager.addSystem(it) }
        manager.start()
        manager.loadScene(scene)
    }

    private fun step(advance: Long = 10) {
        now += advance
        manager.update(1f / 60f)
    }

    @Test
    fun Play_HoldsTheSimulation_UntilTheSpawnAreaIsLoaded() {
        start()
        step()
        assertEquals(0, prefetches, "nothing loads in Edit")
        assertEquals(1, sim.frames)
        playing = true
        step()
        assertEquals(1, prefetches)
        assertTrue(loading.isLoading && manager.paused)
        assertEquals(1, sim.frames, "no simulated frame while loading")
        assertFalse(loading.isOverlayVisible, "a quick load does not flash the screen")
        step(200)
        assertTrue(loading.isOverlayVisible)
        assertSame(scene, loading.overlay.parent)
        future.orFail().complete(Unit)
        step()
        assertFalse(loading.isLoading || manager.paused || loading.isOverlayVisible)
        assertNull(loading.overlay.parent, "never left in the scene (snapshots, saves)")
        assertEquals(2, sim.frames, "the game starts on the frame the area is ready")
        step()
        assertEquals(1, prefetches, "once per Play")
    }

    @Test
    fun NothingToLoad_NeverFreezes() {
        future = null
        start()
        playing = true
        step()
        assertFalse(manager.paused)
        future = CompletableFuture.completedFuture(Unit)
        manager.loadScene(scene)
        step()
        assertFalse(manager.paused || loading.isLoading)
        assertEquals(2, sim.frames)
    }

    @Test
    fun ALoadThatNeverEnds_TimesOut() {
        start()
        playing = true
        step()
        assertTrue(manager.paused)
        step(20_000)
        assertFalse(manager.paused || loading.isOverlayVisible)
        assertEquals(1, reports.size)
    }

    @Test
    fun ScriptsStillCompiling_HoldTheGameAfterTheTerrain_ButNotForever() {
        scriptsReady = false
        start()
        playing = true
        step()
        future.orFail().complete(Unit)
        step(20_000)
        assertTrue(loading.isLoading && manager.paused && loading.isOverlayVisible)
        assertEquals(0, sim.frames)
        assertEquals(0, reports.size)

        step(50_000)
        assertFalse(loading.isLoading || manager.paused || loading.isOverlayVisible)
        assertEquals(1, sim.frames)
        assertEquals(1, reports.size)
    }

    @Test
    fun Splash_HoldsTheGameUntilItIsGone_WhileTheLoadingGoesOnUnderIt() {
        splash = true
        start()
        playing = true
        step()
        assertEquals(1, prefetches, "the loading starts with the splash, not after it")
        future.orFail().complete(Unit)
        repeat(5) { step(1_000) }
        assertTrue(manager.paused)
        assertEquals(0, sim.frames)

        splash = false
        step()
        assertFalse(manager.paused || loading.isLoading || loading.isOverlayVisible)
        assertEquals(1, sim.frames, "the game starts in the first frame without the splash")
    }

    @Test
    fun ClosingThePauseMenuMeanwhile_DoesNotStartTheGameEarly() {
        start()
        playing = true
        step()
        manager.paused = false
        step()
        assertTrue(manager.paused)
        assertEquals(0, sim.frames)
    }

    @Test
    fun Restart_LoadsAgain_AndStop_LeavesThePauseToTheHost() {
        start()
        playing = true
        step()
        future.orFail().complete(Unit)
        step()
        future = CompletableFuture()
        manager.loadScene(scene)
        step()
        assertEquals(2, prefetches)
        assertTrue(loading.isLoading && manager.paused)
        step(200)
        playing = false
        manager.paused = false
        step()
        assertFalse(loading.isLoading || loading.isOverlayVisible)
        assertNull(loading.overlay.parent)
    }

    @Test
    fun ExportedGameStart_TerrainAroundTheFocusIsResident_BeforeTheFirstSimulatedFrame() {
        val terrain = TerrainComponent(sizeMetres = 1024f, chunkQuads = 32, streaming = TerrainStreaming.ON, recipe = TerrainPreset.ROLLING_HILLS.recipe(), biomes = mutableListOf())
        val world = Scene("World")
        world.addChild(GameObject("Terrain").addComponent(Transform()).addComponent(terrain))
        world.addChild(GameObject("Player").addComponent(Transform().apply { worldMatrix.translation(300f, 0f, -200f) }).addComponent(StreamingFocus()))
        val stream = TerrainStreamingSystem(executor = { it.run() }).apply { rings = StreamingRings(32f, 96f) }
        var detailedAtStart = false
        val game = SystemManager()
        val gameplay = Simulation {
            val field = terrain.runtime.heightField.orFail()
            detailedAtStart = field.isDetailed(300f, -200f) && field.isDetailed(380f, -200f)
        }
        val gate = SpawnLoadingSystem(
            playing = { true },
            setFrozen = { game.paused = it },
            prefetch = { stream.prefetchFocuses() },
        )
        listOf(TerrainSystem(debounceSeconds = 0f), stream, gate, gameplay).forEach { game.addSystem(it) }
        game.start()
        game.loadScene(world)
        var frames = 0
        while (gameplay.frames == 0 && frames < 60) { game.update(1f / 60f); frames++ }
        assertTrue(frames > 2, "it waited for the chunk loads")
        assertEquals(1, gameplay.frames)
        assertTrue(detailedAtStart, "no pop-in: the detail ring around the player is resident on the first frame")
    }

    @Test
    fun GraphicsQuality_PicksTheRingsTheStreamingSystemUses() {
        try {
            TerrainStreamingSettings.applyQuality("LOW")
            assertEquals(StreamingRings.forQuality("LOW"), TerrainStreamingSettings.rings)
            TerrainStreamingSettings.applyQuality(null)
            assertEquals(StreamingRings(), TerrainStreamingSettings.rings)
        } finally {
            TerrainStreamingSettings.rings = StreamingRings()
        }
    }
}
