package com.pafoid.skate.android

import android.opengl.GLES20
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.render.graph.PassTimings
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Scratch probe, removed after the device session. Same session, rounds of 4 s:
 * - "finish": glFinish after each frame's commands, so the next frame's first timed span (ShadowPass) starts on an idle
 *   GPU. If ShadowPass's GPU time falls from ~26 ms to its own cost, the timer was counting earlier work, not shadows.
 * - batching off/on at thermal 0.
 */
@RunWith(AndroidJUnit4::class)
class ShadowTimerProbeTest {
    @Volatile private var batching = true
    @Volatile private var finish = false
    @Volatile private var recording = false
    @Volatile private var started = false
    private val timings = PassTimings()
    private val cpu = HashMap<String, Long>()
    private val gpu = HashMap<String, Long>()
    private val gpuFrames = HashMap<String, Int>()
    private var frames = 0
    private var firstNs = 0L
    private var lastNs = 0L
    private var updateNs = 0L
    private var draws = 0L
    private lateinit var scenario: ActivityScenario<PlayerActivity>

    private fun frame(f: EngineGame.Frame) {
        started = true
        f.engine.renderer.renderResources.renderPasses.geometry.instancing.enabled = batching
        f.engine.renderer.renderResources.renderers.model.parts.enabled = batching
        if (finish) GLES20.glFinish()
        if (!recording) return
        synchronized(this) {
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
                val id = passes[i].id
                cpu[id] = (cpu[id] ?: 0L) + timings.cpuNs[i]
                if (timings.gpuNs[i] > 0) {
                    gpu[id] = (gpu[id] ?: 0L) + timings.gpuNs[i]
                    gpuFrames[id] = (gpuFrames[id] ?: 0) + 1
                }
                draws += timings.draws[i]
            }
        }
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
        PlayerActivity.gameFactory = { EngineGame() }
    }

    private fun shell(command: String): String = runCatching {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes().decodeToString().trim() }
    }.getOrDefault("?")

    private fun clocks(): String {
        val cpus = (0..8).joinToString("/") { shell("cat /sys/devices/system/cpu/cpu$it/cpufreq/scaling_cur_freq").ifEmpty { "-" } }
        val gpuFreq = shell("cat /sys/class/misc/mali0/device/cur_freq").ifEmpty { "-" }
        val power = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(PowerManager::class.java)
        return "cpu kHz $cpus gpu $gpuFreq headroom %.2f".format(power.getThermalHeadroom(0))
    }

    private fun round(tag: String, seconds: Long = 4) {
        Thread.sleep(1_500)
        synchronized(this) {
            frames = 0; updateNs = 0; draws = 0
            cpu.clear(); gpu.clear(); gpuFrames.clear()
        }
        val clocksBefore = clocks()
        recording = true
        Thread.sleep(seconds * 1000)
        recording = false
        Thread.sleep(100)
        val state = DeviceState.read(withForeground = true)
        synchronized(this) {
            val n = frames.coerceAtLeast(1)
            val fps = (frames - 1) / ((lastNs - firstNs) / 1e9)
            val passes = cpu.keys.sortedByDescending { cpu[it] }.joinToString(", ") {
                "%s cpu %.2f gpu %s".format(it, cpu.getValue(it) / 1e6 / n,
                    gpu[it]?.let { g -> "%.2f".format(g / 1e6 / gpuFrames.getValue(it)) } ?: "-")
            }
            val gpuSum = gpu.keys.sumOf { gpu.getValue(it).toDouble() / gpuFrames.getValue(it) } / 1e6
            val cpuSum = cpu.values.sum() / 1e6 / n
            Log.i(
                PlayerActivity.TAG,
                "REN112 %s: fps %.1f update %.2f ms (passes cpu %.2f, rest %.2f) gpu sum %.2f ms draws %d; %s; thermal %d powersave %s charging %s fg %s; %s"
                    .format(tag, fps, updateNs / 1e6 / n, cpuSum, updateNs / 1e6 / n - cpuSum, gpuSum, draws / n, passes,
                        state.thermalStatus, state.powerSave, state.charging, state.foreground, clocksBefore),
            )
        }
    }

    @Test
    fun probe() {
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
        Log.i(PlayerActivity.TAG, "REN112 start: ${DeviceState.read(withForeground = false)}; ${clocks()}")
        scenario = ActivityScenario.launch(PlayerActivity::class.java)
        val end = System.nanoTime() + 300_000_000_000L
        while (!started) { check(System.nanoTime() < end); Thread.sleep(50) }
        Thread.sleep(10_000)
        // As ShowcasePlayerTest records: 15 s, master defaults
        round("baseline15", seconds = 15)
        for ((i, f) in listOf(true, false, false, true).withIndex()) {
            finish = f
            round("timer round $i finish $f")
        }
        finish = false
        for ((i, on) in listOf(false, true, true, false, false, true, true, false).withIndex()) {
            batching = on
            round("batching round $i batching $on")
        }
        batching = true
        round("baseline15 end", seconds = 15)
    }
}
