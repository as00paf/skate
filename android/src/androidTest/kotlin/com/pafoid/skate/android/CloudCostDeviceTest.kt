package com.pafoid.skate.android

import android.opengl.GLES30
import android.os.PowerManager
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudQuality
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.graph.PassTimings
import com.pafoid.skate.engine.ui.PauseMenuSystem
import org.joml.Vector3f
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class CloudCostDeviceTest {
    private enum class View(val pitch: Float?) { SCENE(null), HORIZON(0f), SKY(SKY_PITCH) }

    private val record = Record()
    private val clouds = CloudLayerComponent(quality = CloudQuality.FLAT)
    private val preconditions = FpsPreconditions(DeviceState.ownPackage)
    private var sceneCamera: Transform? = null
    private var activity: ActivityScenario<PlayerActivity>? = null

    @After
    fun tearDown() {
        runCatching { activity?.close() }
        PlayerActivity.gameFactory = { EngineGame() }
        record.release()
    }

    @Test
    fun flatClouds_costPerFrame_withTheDeviceStateBesideEachBlock() {
        val user = DeviceState.inUseBy()
        report("device before: ${state()}, in use by ${user ?: "nobody"}")
        assumeTrue("the device is in use: $user", user == null)
        val waiting = preconditions.awaitReady({ DeviceState.read() })
        report("preconditions before the launch: ${waiting.ifEmpty { listOf("met") }}")

        launch()
        val totals = View.entries.associateWith { ArrayList<AbBlocks>() }
        ROUNDS.forEachIndexed { i, view ->
            coolDown()
            look(view)
            totals.getValue(view) += abRound(i, view)
            drawCost(i, view)
        }
        shots()
        totals.forEach { (view, rounds) ->
            report("$view: ${rounds.sumOf { it.validPairs }} valid pairs of ${rounds.sumOf { it.count / 2 }}")
        }
    }

    private fun launch() {
        val testApk = InstrumentationRegistry.getInstrumentation().context
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack(PACK) },
                readScriptAsset = { _, path -> PlayerFiles(testApk).readAsset(path) },
                onFrame = record::frame,
            )
        }
        ScreenAwake.wake()
        activity = ActivityScenario.launch(PlayerActivity::class.java)
        record.await("the splash to end", LOAD_TIMEOUT_SECONDS) {
            record.frames > 0 && record.onFrame { !it.renderer.renderResources.renderers.splash.isShowing }
        }
        record.onFrame { engine ->
            checkNotNull(engine.sceneManager.currentScene).addComponent(clouds)
            sceneCamera = engine.cameraManager.transform
        }
        record.await("the cloud textures") { record.onFrame { it.renderer.renderResources.renderPasses.clouds.drew } }
        val tier = record.onFrame { it.renderer.renderResources.renderPasses.clouds.tier }
        assertEquals(CloudTier.FLAT, tier)
        Thread.sleep(FADE_MS)
        report("flat layer drawn at ${record.size} on ${record.backend}")
    }

    private fun coolDown() {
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

    private fun pauseMenu(engine: Engine) = engine.systemManager.getSystem<PauseMenuSystem>()

    private fun look(view: View) = record.onFrame { engine ->
        val scene = checkNotNull(sceneCamera)
        engine.cameraManager.transform = view.pitch?.let { pitch ->
            Transform(translation = scene.worldMatrix.getTranslation(Vector3f())).apply {
                setEulerDegrees(pitch, 0f, 0f)
                worldMatrix.translationRotateScale(translation, orientation, scale)
            }
        } ?: scene
    }

    private fun abRound(round: Int, view: View): AbBlocks {
        val blocks = AbBlocks(BLOCKS)
        while (!blocks.done) {
            val on = blocks.nextIsOn
            record.onFrame { clouds.enabled = on }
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
            val numbers = values.entries.joinToString { "${it.key} %.2f".format(it.value) }
            val label = "round $round $view ${if (on) "on " else "off"}"
            report("$label: $numbers; ${state()} ${run.invalidReasons}")
        }
        record.onFrame { clouds.enabled = true }
        for (metric in METRICS) {
            val cost = blocks.cost(metric)
            val text = cost?.run {
                "off %.2f, on %.2f, cost %.2f (%.2f to %.2f, %d pairs)".format(off, on, median, min, max, pairs)
            }
            report("round $round $view $metric: ${text ?: "no valid pair"}")
        }
        return blocks
    }

    private fun drawCost(round: Int, view: View) {
        for (coverage in listOf(clouds.coverage, 1f)) {
            val before = clouds.coverage
            record.onFrame { clouds.coverage = coverage }
            val costs = List(DRAW_REPEATS) {
                record.onFrame { engine -> (time(engine, DRAWS_MANY) - time(engine, DRAWS_FEW)) / DRAWS_BETWEEN }
            }
            record.onFrame { clouds.coverage = before }
            val spread = "%.3f to %.3f".format(costs.min(), costs.max())
            val median = "%.3f".format(AbBlocks.median(costs))
            val label = "round $round $view one draw, coverage $coverage"
            report("$label: $median ms ($spread, $DRAW_REPEATS runs); ${state()}")
        }
    }

    private fun time(engine: Engine, draws: Int): Double {
        val scene = checkNotNull(engine.sceneManager.currentScene)
        val pass = engine.renderer.renderResources.renderPasses.clouds
        GLES30.glFinish()
        val start = System.nanoTime()
        repeat(draws) { pass.execute(scene) }
        GLES30.glFinish()
        assertTrue("the pass draws", pass.drew)
        return (System.nanoTime() - start) / NS_PER_MS
    }

    private fun shots() {
        for (view in View.entries) {
            look(view)
            for (on in listOf(true, false)) {
                record.onFrame { clouds.enabled = on }
                record.awaitFrames(SETTLE_FRAMES)
                report(LogScreenshot.take(SHOT, "$view-${if (on) "on" else "off"}"))
            }
        }
    }

    private fun state(): String {
        val conditions = DeviceState.read()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val power = context.getSystemService(PowerManager::class.java)
        return "thermal %d, headroom %.2f, charging %s, battery saver %s, screen %s".format(
            conditions.thermalStatus, power.getThermalHeadroom(0), conditions.charging, conditions.powerSave,
            if (power.isInteractive) "on" else "off",
        )
    }

    private fun report(text: String) {
        Log.i(PlayerActivity.TAG, "$REPORT $text")
    }

    private class Record {
        @Volatile var frames = 0
            private set

        @Volatile var size = ""
            private set

        @Volatile var backend = ""
            private set

        private val tasks = ConcurrentLinkedQueue<(Engine) -> Unit>()
        private val timings = PassTimings()
        private var recording = false
        private var count = 0
        private var gpuCount = 0
        private var firstNs = 0L
        private var lastNs = 0L
        private var updateNs = 0L
        private var gpuNs = 0L
        private var cloudGpuNs = 0L
        private var cloudCpuNs = 0L

        fun frame(frame: EngineGame.Frame) {
            if (frames == 0) {
                size = "${frame.width}x${frame.height}"
                backend = "${frame.device.caps.backend} (${frame.device.caps.version})"
            }
            if (recording) add(frame)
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
            val index = graph.info().passes.indexOfFirst { it.id == CLOUD_PASS }
            if (index >= 0) {
                cloudGpuNs += timings.gpuNs[index].coerceAtLeast(0L)
                cloudCpuNs += timings.cpuNs[index].coerceAtLeast(0L)
            }
        }

        fun start() {
            onFrame {
                count = 0
                gpuCount = 0
                updateNs = 0L
                gpuNs = 0L
                cloudGpuNs = 0L
                cloudCpuNs = 0L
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
                put(CLOUD_GPU, cloudGpuNs / NS_PER_MS / intervals)
                put(CLOUD_CPU, cloudCpuNs / NS_PER_MS / intervals)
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

    private companion object {
        const val REPORT = "[cloud-cost]"
        const val SHOT = "[cloud-shot]"
        const val PACK = "showcase.bin"
        const val CLOUD_PASS = "CloudCompositePass"

        const val FRAME = "frame ms"
        const val UPDATE = "update ms"
        const val GPU = "gpu passes ms"
        const val CLOUD_GPU = "cloud gpu ms"
        const val CLOUD_CPU = "cloud cpu ms"
        val METRICS = listOf(FRAME, UPDATE, GPU, CLOUD_GPU, CLOUD_CPU)

        val ROUNDS = listOf(View.SCENE, View.HORIZON, View.SKY, View.SKY, View.HORIZON, View.SCENE)
        const val BLOCKS = 8
        const val BLOCK_MS = 2_500L
        const val SWITCH_MS = 500L
        const val COOL_MS = 30_000L
        const val FADE_MS = 1_500L
        const val SETTLE_FRAMES = 10
        const val SKY_PITCH = -40f

        const val DRAWS_FEW = 8
        const val DRAWS_MANY = 40
        const val DRAWS_BETWEEN = DRAWS_MANY - DRAWS_FEW
        const val DRAW_REPEATS = 5

        const val LOAD_TIMEOUT_SECONDS = 300L
        const val WAIT_SECONDS = 60L
        const val FRAME_TIMEOUT_SECONDS = 15L
        const val POLL_MS = 20L
        const val NS_PER_MS = 1e6
    }
}
