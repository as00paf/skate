package com.pafoid.skate.android

import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.graph.PassTimings
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BatchingAbProbeTest {
    @Volatile private var want = true
    @Volatile private var recording = false
    private val timings = PassTimings()
    private var frames = 0
    private var firstNs = 0L
    private var lastNs = 0L
    private var updateNs = 0L
    private var geoCpu = 0L
    private var shadowCpu = 0L
    private var draws = 0L
    private var geoDraws = 0L
    private var shadowDraws = 0L
    private var instanced = 0L
    @Volatile private var started = false
    private lateinit var scenario: ActivityScenario<PlayerActivity>

    private fun frame(f: EngineGame.Frame) {
        started = true
        f.engine.renderer.renderResources.renderPasses.geometry.instancing.enabled = want
        f.engine.renderer.renderResources.renderers.model.parts.enabled = want
        if (!recording) return
        val now = System.nanoTime()
        if (frames == 0) firstNs = now
        lastNs = now
        frames++
        updateNs += f.updateNs
        val graph = f.engine.renderer.renderGraph
        graph.readTimings(timings)
        val passes = graph.info().passes
        for (i in passes.indices) {
            if (i >= timings.size) break
            when (passes[i].id) {
                "GeometryPass" -> { geoCpu += timings.cpuNs[i]; geoDraws += timings.draws[i] }
                "ShadowPass" -> { shadowCpu += timings.cpuNs[i]; shadowDraws += timings.draws[i] }
            }
            draws += timings.draws[i]
        }
        instanced += EngineStats.meshesInstanced.get()
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
        PlayerActivity.gameFactory = { EngineGame() }
    }

    @Test
    fun ab() {
        val testApk = InstrumentationRegistry.getInstrumentation().context
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack("showcase.bin") },
                readScriptAsset = { _, path -> PlayerFiles(testApk).readAsset(path) },
                onFrame = ::frame,
            )
        }
        ScreenAwake.wake()
        FpsPreconditions(DeviceState.ownPackage).awaitReady({ DeviceState.read() })
        scenario = ActivityScenario.launch(PlayerActivity::class.java)
        val end = System.nanoTime() + 300_000_000_000L
        while (!started) { check(System.nanoTime() < end); Thread.sleep(50) }
        Thread.sleep(40_000)
        val order = listOf(false, true, true, false, false, true, true, false)
        for ((round, on) in order.withIndex()) {
            want = on
            Thread.sleep(1_500)
            synchronized(this) { frames = 0; updateNs = 0; geoCpu = 0; shadowCpu = 0; draws = 0; geoDraws = 0; shadowDraws = 0; instanced = 0 }
            recording = true
            Thread.sleep(4_000)
            recording = false
            Thread.sleep(100)
            val state = DeviceState.read(withForeground = true)
            val n = frames.coerceAtLeast(1)
            val fps = (frames - 1) / ((lastNs - firstNs) / 1e9)
            Log.i(
                PlayerActivity.TAG,
                "REN111AB round %d batching %s: fps %.1f update %.2f ms geometry cpu %.2f ms shadow cpu %.2f ms draws %d geometry %d shadow %d instanced %d thermal %d powersave %s fg %s"
                    .format(round, on, fps, updateNs / 1e6 / n, geoCpu / 1e6 / n, shadowCpu / 1e6 / n, draws / n, geoDraws / n, shadowDraws / n, instanced / n,
                        state.thermalStatus, state.powerSave, state.foreground),
            )
        }
    }
}
