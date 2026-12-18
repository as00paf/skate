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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The player plays the FeatureShowcase pack (the test APK's `showcase.bin`, packed by the CLI at build time) through
 * the engine runtime: the default scene loads, its Kotlin scripts load from the dex beside the pack, and the scene
 * renders to the window. It records the frame rate under the mobile quality tier, and keeps rendering the same scene
 * after a pause, a stop (the window goes away) and a context loss.
 */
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
        // A throttled phone halves the showcase's frame rate: let it cool before the game heats it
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
        // The next showcase test loads another one: this one must be gone. Only this test's own record and
        // probe may still hold it here, so they let go first.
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
        record.await("the showcase's $KOTLIN_SCRIPTS Kotlin scripts to load from dex (${record.kotlinLoads} so far)") {
            record.kotlinLoads >= KOTLIN_SCRIPTS
        }
        // The game module, loaded from its dex, installed its system
        if (ShowcaseModuleTest.moduleEntry(PlayerFiles(InstrumentationRegistry.getInstrumentation().context)) == ShowcaseModuleTest.PROBE_ENTRY) {
            record.await("the game module's system to update (${record.probeUpdates} so far)") { record.probeUpdates >= 3 }
        }
        // 30 fps is the target on GL ES 3.2 hardware; the emulator's GL ES 3.0 translator records only. A run the phone
        // made not comparable (throttled, battery saver, charging, another app in front) records its rate and why, not
        // a failure.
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

    /** The game runs, so objects come and go (debris, pickups); a reloaded scene would have none of the first ones. */
    private fun assertKept(scene: Scene, objects: List<GameObject>, `when`: String) {
        record.awaitFrames()
        assertSame("the same scene $`when`", scene, record.scene)
        val capture = record.capture()
        val current = capture.objects.toSet()
        val kept = objects.count { it in current }
        assertTrue("the scene kept its objects $`when` ($kept of ${objects.size})", kept >= objects.size * 9 / 10)
        assertRendered(capture, `when`)
    }

    /** A rendered 3D scene has many colours; a cleared or broken frame has one or two. */
    private fun assertRendered(capture: Capture, `when`: String) {
        Log.i(PlayerActivity.TAG, "Showcase frame $`when`: ${capture.colours} colours")
        assertTrue("the window shows the scene $`when` (${capture.colours} colours)", capture.colours >= MIN_COLOURS)
    }

    /** [objects]: the scene's top-level objects, read on the frame thread with the pixels. */
    class Capture(val width: Int, val height: Int, val colours: Int, val objects: List<GameObject>)

    class Record(private val probe: FrameRateProbe) {
        @Volatile var frames = 0
        @Volatile var scene: Scene? = null
        @Volatile var backend = ""
        @Volatile var kotlinLoads = 0
        /** Updates of the probe module's system; -1 while it does not run. */
        @Volatile var probeUpdates = -1
        private var moduleSystem: Pair<Any, java.lang.reflect.Method>? = null
        @Volatile private var request: CopyOnWriteArrayList<Capture>? = null

        /** Drops what reaches the engine, once the game has closed. */
        fun release() {
            scene = null
            moduleSystem = null
            request = null
            probe.release()
        }

        fun frame(frame: EngineGame.Frame) {
            backend = "${frame.device.caps.backend} (${frame.device.caps.version})"
            scene = frame.engine.sceneManager.currentScene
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

        /** The module system a host's `GuardedSystem` (internal to the runtime) runs. */
        private fun unguarded(system: Any): Any =
            if (system.javaClass.simpleName == "GuardedSystem") system.javaClass.getMethod("getInner").invoke(system)!! else system

        /** The window's pixels, read on the frame thread after the frame is presented. */
        private fun read(frame: EngineGame.Frame): Capture {
            val pixels = ByteBuffer.allocateDirect(frame.width * frame.height * 4)
            frame.device.readPixels(null, 0, IntRect(0, 0, frame.width, frame.height), PixelFormat.RGBA8, pixels)
            val colours = HashSet<Int>()
            pixels.rewind()
            // Every 4th pixel of every 4th row is plenty to count colours; big-endian RGBA, alpha dropped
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

        /** Frames stop once the host has paused the game. */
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

        /** The showcase loads its scene, terrain and textures before the first frame; a cold emulator is slow. */
        const val LOAD_TIMEOUT_SECONDS = 300L
        const val MIN_COLOURS = 64
        const val MIN_FPS = 30.0

        /** The showcase's four and the instructions' one, as `ShowcaseScriptsTest` counts them. */
        const val KOTLIN_SCRIPTS = 5
    }
}
