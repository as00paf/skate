package com.pafoid.skate.android

import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Scratch probe, delete after use: showcase variants interleaved in one session, fps and CPU per window. */
@RunWith(AndroidJUnit4::class)
class PassCostProbeTest {
    @Volatile private var frames = 0
    @Volatile private var cpuNs = 0L
    @Volatile private var started = false
    @Volatile private var variant = "base"
    private var applied = ""
    private lateinit var scenario: ActivityScenario<PlayerActivity>

    @Before
    fun setUp() {
        val testApk = InstrumentationRegistry.getInstrumentation().context
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack("showcase.bin") },
                readScriptAsset = { _, path -> PlayerFiles(testApk).readAsset(path) },
                onFrame = ::frame,
            )
        }
        ScreenAwake.wake()
        scenario = ActivityScenario.launch(PlayerActivity::class.java)
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
        PlayerActivity.gameFactory = { EngineGame() }
    }

    private fun frame(frame: EngineGame.Frame) {
        started = true
        val v = variant
        if (v != applied) {
            applied = v
            val passes = frame.engine.renderer.renderGraph.getAllPasses()
            PostProcessConfig.shared.maxSsrSteps = if (v == "base") Int.MAX_VALUE else 0
            ShadowSettings.localUpdatesPerFrame = if (v == "local1") 1 else 2
            for (p in passes) {
                p.isEnabled = when (p.name) {
                    "WaterPass" -> v != "noWater"
                    "ShadowPass" -> v != "noShadow"
                    "TerrainPass" -> v != "noTerrain"
                    "PostProcessPass" -> v != "noPost"
                    else -> p.isEnabled
                }
            }
        }
        frames++
        cpuNs += frame.updateNs
    }

    @Test
    fun variants() {
        val end = System.nanoTime() + 300_000_000_000L
        while (!started) { check(System.nanoTime() < end); Thread.sleep(10) }
        Thread.sleep(20_000)
        val all = listOf("base", "ssr0", "noWater", "noShadow", "noTerrain", "noPost")
        val fps = all.associateWith { ArrayList<Double>() }
        val cpu = all.associateWith { ArrayList<Double>() }
        for (round in 0 until 3) {
            for (v in all) {
                variant = v
                Thread.sleep(1_500)
                val f0 = frames; val c0 = cpuNs; val t0 = System.nanoTime()
                Thread.sleep(6_000)
                val n = frames - f0
                val rate = n / ((System.nanoTime() - t0) / 1e9)
                fps.getValue(v) += rate
                cpu.getValue(v) += (cpuNs - c0) / 1e6 / n.coerceAtLeast(1)
                Log.i(PlayerActivity.TAG, "PassCost round %d %s %.1f fps, update %.1f ms".format(round, v, rate, cpu.getValue(v).last()))
            }
        }
        for (v in all) Log.i(PlayerActivity.TAG, "PassCost %s: mean %.1f fps (%s), update %.1f ms".format(
            v, fps.getValue(v).average(), fps.getValue(v).joinToString { "%.1f".format(it) }, cpu.getValue(v).average()))
        variant = "base"
    }
}
