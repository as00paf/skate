package com.pafoid.skate.android

import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.render.rhi.RhiContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.ref.WeakReference

/**
 * Closing the player releases the game: once the activity finishes, its engine, scene, assets and GL ES
 * device can be collected and its EGL context is destroyed, so a relaunch in the same process (Android keeps it)
 * loads the FeatureShowcase again without running out of heap.
 */
@RunWith(AndroidJUnit4::class)
class PlayerReleaseTest {
    private lateinit var scenario: ActivityScenario<PlayerActivity>

    @Before
    fun setUp() {
        ScreenAwake.wake()
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
        PlayerActivity.gameFactory = { EngineGame() }
    }

    @Test
    fun closingThePlayer_releasesTheEngineAndItsContext_andARelaunchPlaysAgain() {
        val first = launch()
        first.awaitFrames()
        Log.i(PlayerActivity.TAG, "Release test: first showcase playing (${first.frames} frames)")
        scenario.close()

        // onDestroy waits 5 s at most for the frame thread; a big scene may take longer to tear down
        first.await("the game to close") { RhiContext.device == null && !first.contextAlive() }
        assertEquals("the context's device is gone", null, RhiContext.device)
        assertFalse("the EGL context is destroyed", first.contextAlive())
        first.awaitCollected()
        Log.i(PlayerActivity.TAG, "Release test: the first game was collected")

        val second = launch()
        second.awaitFrames()
        assertTrue("the relaunch has a context", second.contextAlive())
        assertNotSame("the relaunch made a new context", first.context, second.context)
        Log.i(PlayerActivity.TAG, "Release test: the relaunch plays (${second.frames} frames)")
    }

    private fun launch(): Watch {
        val testApk = InstrumentationRegistry.getInstrumentation().context
        val watch = Watch()
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack(PACK) },
                readScriptAsset = { _, path -> PlayerFiles(testApk).readAsset(path) },
                onFrame = watch::frame,
            )
        }
        scenario = ActivityScenario.launch(PlayerActivity::class.java)
        return watch
    }

    /** What one game made, held weakly: the watch must not be what keeps it. */
    class Watch {
        @Volatile var frames = 0
        @Volatile var context: EGLContext? = null
        @Volatile private var display: EGLDisplay? = null
        @Volatile private var refs: Map<String, WeakReference<Any>> = emptyMap()

        fun frame(frame: EngineGame.Frame) {
            if (refs.isEmpty()) {
                val engine = frame.engine
                refs = linkedMapOf(
                    "engine" to WeakReference(engine),
                    "scene" to WeakReference(engine.sceneManager.currentScene),
                    "assets" to WeakReference(engine.assetsManager),
                    "renderer" to WeakReference(engine.renderer),
                    "systems" to WeakReference(engine.systemManager),
                    "audio" to WeakReference(engine.audioEngine),
                    "device" to WeakReference(frame.device),
                )
                context = EGL14.eglGetCurrentContext()
                display = EGL14.eglGetCurrentDisplay()
            }
            frames++
        }

        fun awaitFrames(count: Int = 3) {
            val end = System.nanoTime() + LOAD_TIMEOUT_SECONDS * 1_000_000_000L
            while (frames < count) {
                check(System.nanoTime() < end) { "timed out waiting for $count frames ($frames)" }
                Thread.sleep(20)
            }
        }

        fun await(what: String, condition: () -> Boolean) {
            val end = System.nanoTime() + COLLECT_TIMEOUT_SECONDS * 1_000_000_000L
            while (!condition()) {
                check(System.nanoTime() < end) { "timed out waiting for $what" }
                Thread.sleep(20)
            }
        }

        /** False once the context is destroyed: EGL no longer answers for it. */
        fun contextAlive(): Boolean {
            val value = IntArray(1)
            return EGL14.eglQueryContext(display, context, EGL14.EGL_CONTEXT_CLIENT_VERSION, value, 0)
        }

        /** Collects until every watched object is gone; names those still reachable when it gives up. */
        fun awaitCollected() {
            val end = System.nanoTime() + COLLECT_TIMEOUT_SECONDS * 1_000_000_000L
            while (true) {
                Runtime.getRuntime().gc()
                System.runFinalization()
                val alive = refs.filterValues { it.get() != null }.keys
                if (alive.isEmpty()) return
                check(System.nanoTime() < end) { "still reachable after the activity closed: $alive" }
                Thread.sleep(200)
            }
        }
    }

    private companion object {
        const val PACK = "showcase.bin"
        const val LOAD_TIMEOUT_SECONDS = 300L
        const val COLLECT_TIMEOUT_SECONDS = 30L
    }
}
