package com.pafoid.skate.android

import android.opengl.GLES30
import android.os.PowerManager
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.graph.PassTimings
import com.pafoid.skate.engine.ui.PauseMenuSystem
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PassCostBench(private val reportTag: String, private val shotTag: String, passId: String) {
    val record = Record(passId)
    private val preconditions = FpsPreconditions(DeviceState.ownPackage)
    private var activity: ActivityScenario<PlayerActivity>? = null

    fun close() {
        runCatching { activity?.close() }
        PlayerActivity.gameFactory = { EngineGame() }
        record.release()
    }

    fun requireFreeDevice() {
        DeviceState.awaitSilence()
        val reason = DeviceState.asleepOrLocked() ?: DeviceState.notFree()
        report("device before: ${state()}, ${reason ?: "free"}")
        assumeTrue("the device is not free: $reason", reason == null)
        val waiting = preconditions.awaitReady({ DeviceState.read() })
        report("preconditions before the launch: ${waiting.ifEmpty { listOf("met") }}")
    }

    fun launchShowcase() {
        val testApk = InstrumentationRegistry.getInstrumentation().context
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack(PACK) },
                readScriptAsset = { _, path -> PlayerFiles(testApk).readAsset(path) },
                onFrame = record::frame,
            )
        }
        activity = ActivityScenario.launch(PlayerActivity::class.java)
        record.await("the splash to end", LOAD_TIMEOUT_SECONDS) {
            record.frames > 0 && record.onFrame { !it.renderer.renderResources.renderers.splash.isShowing }
        }
        report("running at ${record.size} on ${record.backend}, debuggable ${DeviceState.debuggable}")
    }

    fun holdDaylight() = record.onFrame { engine ->
        val clock = checkNotNull(engine.sceneManager.currentScene?.getComponent<DayNightCycleComponent>())
        clock.timeOfDay = MORNING
        clock.timeScale = 0f
    }

    fun coolDown() {
        val scenario = checkNotNull(activity)
        scenario.moveToState(Lifecycle.State.STARTED)
        Thread.sleep(COOL_MS)
        val left = preconditions.awaitReady({ DeviceState.read() })
        if (left.isNotEmpty()) report("after the pause: ${left.joinToString("; ")}")
        scenario.moveToState(Lifecycle.State.RESUMED)
        record.awaitFrames(SETTLE_FRAMES)
        record.onFrame { pauseMenu(it)?.close() }
        record.awaitFrames(SETTLE_FRAMES)
    }

    fun abRound(label: String, switch: (Boolean) -> Unit): AbBlocks {
        val blocks = AbBlocks(BLOCKS)
        while (!blocks.done) {
            val on = blocks.nextIsOn
            record.onFrame { switch(on) }
            Thread.sleep(SWITCH_MS)
            val foreground = DeviceState.read(withForeground = true)
            record.start()
            Thread.sleep(BLOCK_MS)
            val values = record.stop()
            assertFalse("the game is not paused", record.onFrame { pauseMenu(it)?.isOpen == true })
            val run = preconditions.run()
            run.sample(foreground)
            run.sample(DeviceState.read())
            blocks.add(AbBlocks.Block(on, values, run.invalidReasons))
            val numbers = values.entries.joinToString { "${it.key} %.3f".format(it.value) }
            report("$label ${if (on) "on " else "off"}: $numbers; ${state()} ${run.invalidReasons}")
        }
        record.onFrame { switch(true) }
        for (metric in record.metrics) {
            val text = blocks.cost(metric)?.run {
                "off %.3f, on %.3f, cost %.3f (%.3f to %.3f, %d pairs)".format(off, on, median, min, max, pairs)
            }
            report("$label $metric: ${text ?: "no valid pair"}")
        }
        return blocks
    }

    fun reportOneDraw(label: String, draw: (Engine, Scene) -> Unit) {
        val costs = List(DRAW_REPEATS) {
            record.onFrame { (time(it, DRAWS_MANY, draw) - time(it, DRAWS_FEW, draw)) / DRAWS_BETWEEN }
        }
        val spread = "%.3f to %.3f".format(costs.min(), costs.max())
        report("$label: ${"%.3f".format(AbBlocks.median(costs))} ms ($spread, $DRAW_REPEATS runs); ${state()}")
    }

    fun shot(name: String, closeUp: Boolean = false) {
        record.awaitFrames(SETTLE_FRAMES)
        report(LogScreenshot.take(shotTag, name, closeUp))
    }

    fun report(text: String) {
        Log.i(PlayerActivity.TAG, "$reportTag $text")
    }

    private fun time(engine: Engine, draws: Int, draw: (Engine, Scene) -> Unit): Double {
        val scene = checkNotNull(engine.sceneManager.currentScene)
        GLES30.glFinish()
        val start = System.nanoTime()
        repeat(draws) { draw(engine, scene) }
        GLES30.glFinish()
        return (System.nanoTime() - start) / NS_PER_MS
    }

    private fun pauseMenu(engine: Engine) = engine.systemManager.getSystem<PauseMenuSystem>()

    private fun state(): String {
        val conditions = DeviceState.read()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val power = context.getSystemService(PowerManager::class.java)
        return "thermal %d, headroom %.2f, charging %s, battery saver %s, screen %s".format(
            conditions.thermalStatus, power.getThermalHeadroom(0), conditions.charging, conditions.powerSave,
            if (power.isInteractive) "on" else "off",
        )
    }

    class Record(private val passId: String) {
        @Volatile var frames = 0
            private set

        @Volatile var size = ""
            private set

        @Volatile var backend = ""
            private set

        val metrics = listOf(FRAME, UPDATE, GPU, "$passId gpu ms", "$passId cpu ms")

        @Volatile var everyFrame: ((Engine) -> Unit)? = null

        private val tasks = ConcurrentLinkedQueue<(Engine) -> Unit>()
        private val timings = PassTimings()
        private var recording = false
        private var count = 0
        private var gpuCount = 0
        private var firstNs = 0L
        private var lastNs = 0L
        private var updateNs = 0L
        private var gpuNs = 0L
        private var passGpuNs = 0L
        private var passCpuNs = 0L

        fun frame(frame: EngineGame.Frame) {
            if (frames == 0) {
                size = "${frame.width}x${frame.height}"
                backend = "${frame.device.caps.backend} (${frame.device.caps.version}), ${frame.device.features}"
            }
            if (recording) add(frame)
            everyFrame?.invoke(frame.engine)
            while (true) tasks.poll()?.invoke(frame.engine) ?: break
            frames++
        }

        private fun add(frame: EngineGame.Frame) {
            lastNs = System.nanoTime()
            if (count++ == 0) {
                firstNs = lastNs
                return
            }
            updateNs += frame.updateNs
            val graph = frame.engine.renderer.renderGraph
            graph.readTimings(timings)
            if (timings.frameGpuNs >= 0) {
                gpuNs += timings.frameGpuNs
                gpuCount++
            }
            val index = graph.info().passes.indexOfFirst { it.id == passId }
            if (index >= 0) {
                passGpuNs += timings.gpuNs[index].coerceAtLeast(0L)
                passCpuNs += timings.cpuNs[index].coerceAtLeast(0L)
            }
        }

        fun start() {
            onFrame {
                count = 0
                gpuCount = 0
                updateNs = 0L
                gpuNs = 0L
                passGpuNs = 0L
                passCpuNs = 0L
                recording = true
            }
        }

        fun stop(): Map<String, Double> = onFrame {
            recording = false
            val intervals = (count - 1).coerceAtLeast(1)
            buildMap {
                put(FRAME, (lastNs - firstNs) / NS_PER_MS / intervals)
                put(UPDATE, updateNs / NS_PER_MS / intervals)
                if (gpuCount > 0) put(GPU, gpuNs / NS_PER_MS / gpuCount)
                put("$passId gpu ms", passGpuNs / NS_PER_MS / intervals)
                put("$passId cpu ms", passCpuNs / NS_PER_MS / intervals)
            }
        }

        fun <T> onFrame(task: (Engine) -> T): T {
            val latch = CountDownLatch(1)
            var result: Result<T>? = null
            tasks += { engine ->
                result = runCatching { task(engine) }
                latch.countDown()
            }
            check(latch.await(FRAME_TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "no frame ran the task (frames: $frames)" }
            return checkNotNull(result).getOrThrow()
        }

        fun awaitFrames(more: Int) {
            val from = frames
            await("$more frames after $from") { frames >= from + more }
        }

        fun await(what: String, timeoutSeconds: Long = WAIT_SECONDS, condition: () -> Boolean) {
            val end = System.nanoTime() + timeoutSeconds * 1_000_000_000L
            while (!condition()) {
                check(System.nanoTime() < end) { "timed out waiting for $what (frames: $frames)" }
                Thread.sleep(POLL_MS)
            }
        }

        fun release() = tasks.clear()
    }

    companion object {
        const val SETTLE_FRAMES = 10

        private const val PACK = "showcase.bin"
        private const val FRAME = "frame ms"
        private const val UPDATE = "update ms"
        private const val GPU = "gpu passes ms"

        private const val MORNING = 9f

        private const val BLOCKS = 8
        private const val BLOCK_MS = 2_500L
        private const val SWITCH_MS = 500L
        private const val COOL_MS = 30_000L

        private const val DRAWS_FEW = 8
        private const val DRAWS_MANY = 40
        private const val DRAWS_BETWEEN = DRAWS_MANY - DRAWS_FEW
        private const val DRAW_REPEATS = 5

        private const val LOAD_TIMEOUT_SECONDS = 300L
        private const val WAIT_SECONDS = 60L
        private const val FRAME_TIMEOUT_SECONDS = 15L
        private const val POLL_MS = 20L
        private const val NS_PER_MS = 1e6
    }
}
