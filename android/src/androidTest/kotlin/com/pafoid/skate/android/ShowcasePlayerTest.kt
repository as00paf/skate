package com.pafoid.skate.android

import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.scripting.host.PrecompiledKotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class ShowcasePlayerTest {
    private val probe = FrameRateProbe("Showcase")
    private val record = Record(probe)
    private val heap = HeapWatch("Showcase")
    private lateinit var scenario: ActivityScenario<PlayerActivity>

    @Before
    fun setUp() {
        val testApk = InstrumentationRegistry.getInstrumentation().context
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack(PACK) },
                readScriptAsset = { _, path -> PlayerFiles(testApk).readAsset(path) },
                onFrame = { frame -> heap.frame(frame); record.frame(frame) },
            )
        }
        ScreenAwake.wake()
        val waiting = FpsPreconditions(DeviceState.ownPackage).awaitReady({ DeviceState.read() })
        if (waiting.isNotEmpty()) {
            Log.w(PlayerActivity.TAG, "Showcase fps preconditions not met before launch: ${waiting.joinToString("; ")}")
        }
        scenario = ActivityScenario.launch(PlayerActivity::class.java)
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
        PlayerActivity.gameFactory = { EngineGame() }
        record.release()
        assertEquals("the showcase's engine is collected after the close", emptySet<String>(), heap.awaitCollected())
    }

    @Test
    fun theShowcase_loadsRendersAndRecordsItsFrameRate_andKeepsItsSceneThroughPauseStopAndContextLoss() {
        record.awaitFrames(LOAD_TIMEOUT_SECONDS)
        val scene = checkNotNull(record.scene) { "a scene is open" }
        val first = record.capture()
        val objects = first.objects
        Log.i(PlayerActivity.TAG, "Showcase test on ${record.backend}: scene '${scene.name}', ${objects.size} objects, " +
            "${first.width}x${first.height}, ${first.colours} colours")
        assertTrue("the scene has objects", objects.isNotEmpty())
        assertRendered(first, "at start")
        val kotlinScripts = record.kotlinScripts
        assertTrue("the scene has Kotlin scripts", kotlinScripts > 0)
        record.await("the scene's $kotlinScripts Kotlin scripts to load from dex (${record.kotlinLoads} so far)") {
            record.kotlinLoads >= kotlinScripts
        }
        if (ShowcaseModuleTest.moduleEntry(PlayerFiles(InstrumentationRegistry.getInstrumentation().context)) == ShowcaseModuleTest.PROBE_ENTRY) {
            record.await("the game module's system to update (${record.probeUpdates} so far)") { record.probeUpdates >= 3 }
        }
        val rate = probe.measure()
        if (rate.gles32 && rate.valid) {
            assertTrue("the showcase holds $MIN_FPS fps (%.1f)".format(rate.fps), rate.fps >= MIN_FPS)
        }

        scenario.moveToState(Lifecycle.State.STARTED)
        record.awaitIdle()
        val pausedAt = record.frames
        Thread.sleep(300)
        assertEquals("no frames while paused", pausedAt, record.frames)
        scenario.moveToState(Lifecycle.State.RESUMED)
        assertKept(scene, objects, "after a pause")

        scenario.moveToState(Lifecycle.State.CREATED)
        record.awaitIdle()
        scenario.moveToState(Lifecycle.State.RESUMED)
        assertKept(scene, objects, "after a stop (new window)")

        scenario.onActivity { it.host.loseContext() }
        record.awaitFrames()
        assertKept(scene, objects, "after a context loss")
    }

    private fun assertKept(scene: Scene, objects: List<GameObject>, `when`: String) {
        record.awaitFrames()
        assertSame("the same scene $`when`", scene, record.scene)
        val capture = record.capture()
        val current = capture.objects.toSet()
        val kept = objects.count { it in current }
        assertTrue("the scene kept its objects $`when` ($kept of ${objects.size})", kept >= objects.size * 9 / 10)
        assertRendered(capture, `when`)
    }

    private fun assertRendered(capture: Capture, `when`: String) {
        Log.i(PlayerActivity.TAG, "Showcase frame $`when`: ${capture.colours} colours")
        assertTrue("the window shows the scene $`when` (${capture.colours} colours)", capture.colours >= MIN_COLOURS)
    }

    class Capture(val width: Int, val height: Int, val colours: Int, val objects: List<GameObject>)

    class Record(private val probe: FrameRateProbe) {
        @Volatile var frames = 0
        @Volatile var scene: Scene? = null
        @Volatile var backend = ""
        @Volatile var kotlinLoads = 0

        @Volatile var kotlinScripts = 0

        @Volatile var probeUpdates = -1
        private var moduleSystem: Pair<Any, java.lang.reflect.Method>? = null
        @Volatile private var request: CopyOnWriteArrayList<Capture>? = null

        fun release() {
            scene = null
            moduleSystem = null
            request = null
            probe.release()
        }

        fun frame(frame: EngineGame.Frame) {
            backend = "${frame.device.caps.backend} (${frame.device.caps.version})"
            val current = frame.engine.sceneManager.currentScene
            if (current != null && current !== scene) {
                kotlinScripts = SceneScripts.of(ScriptLanguage.KOTLIN, SceneScripts.under(current).map { it.path }).size
            }
            scene = current
            val kotlin = frame.engine.systemManager.getSystem<ScriptingSystem>()?.hostFor("any.kts")
            kotlinLoads = (kotlin as? PrecompiledKotlinScriptHost)?.precompiledLoads ?: 0
            val module = moduleSystem ?: frame.engine.systemManager.systems.firstNotNullOfOrNull { system ->
                unguarded(system).takeIf { it.javaClass.name == ShowcaseModuleTest.PROBE_SYSTEM }
                    ?.let { it to it.javaClass.getMethod("getUpdates") }
            }?.also { moduleSystem = it }
            probeUpdates = module?.let { (system, updates) -> updates.invoke(system) as Int } ?: -1
            request?.let { out -> if (out.isEmpty()) out += read(frame) }
            probe.frame(frame)
            frames++
        }

        private fun unguarded(system: Any): Any =
            if (system.javaClass.simpleName == "GuardedSystem") {
                checkNotNull(system.javaClass.getMethod("getInner").invoke(system)) { "a guard without its system" }
            } else {
                system
            }

        private fun read(frame: EngineGame.Frame): Capture {
            val pixels = ByteBuffer.allocateDirect(frame.width * frame.height * 4)
            frame.device.readPixels(null, 0, IntRect(0, 0, frame.width, frame.height), PixelFormat.RGBA8, pixels)
            val colours = HashSet<Int>()
            pixels.rewind()
            for (y in 0 until frame.height step 4) for (x in 0 until frame.width step 4) {
                colours += pixels.getInt((y * frame.width + x) * 4) ushr 8
            }
            val objects = frame.engine.sceneManager.currentScene?.children?.toList().orEmpty()
            return Capture(frame.width, frame.height, colours.size, objects)
        }

        fun capture(): Capture {
            val out = CopyOnWriteArrayList<Capture>()
            request = out
            await("a captured frame") { out.isNotEmpty() }
            request = null
            return out.first()
        }

        fun awaitFrames(timeoutSeconds: Long = 60, count: Int = 3) {
            val from = frames
            await("$count frames after $from", timeoutSeconds) { frames >= from + count }
        }

        fun awaitIdle() {
            var last = -1
            await("frames to stop") {
                val now = frames
                (now == last).also { last = now; Thread.sleep(200) }
            }
        }

        fun await(what: String, timeoutSeconds: Long = 60, condition: () -> Boolean) {
            val end = System.nanoTime() + timeoutSeconds * 1_000_000_000L
            while (!condition()) {
                check(System.nanoTime() < end) { "timed out waiting for $what (frames: $frames)" }
                Thread.sleep(10)
            }
        }
    }

    private companion object {
        const val PACK = "showcase.bin"

        const val LOAD_TIMEOUT_SECONDS = 300L
        const val MIN_COLOURS = 64
        const val MIN_FPS = 30.0
    }
}
