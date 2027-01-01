package com.pafoid.skate.android

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class FallingBlocksDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val probe = FrameRateProbe("Falling Blocks")
    private val record = Record(probe)
    private var activity: ActivityScenario<PlayerActivity>? = null
    private val errors = mutableListOf<String>()

    @Before
    fun setUp() {
        val user = DeviceState.inUseBy()
        assumeTrue("the device is in use: $user", user == null)
    }

    @After
    fun tearDown() {
        runCatching { activity?.close() }
        PlayerActivity.gameFactory = { EngineGame() }
        record.release()
    }

    @Test
    fun fallingBlocks_menuTouchPadAndBestScore_workOnTheDevice() {
        shell("logcat -G 16M")
        clearSaves()
        val launchedAt = SystemClock.elapsedRealtime()
        launch()

        awaitScene(MENU)
        val menuAt = SystemClock.elapsedRealtime()
        awaitSplash()
        val splashMs = SystemClock.elapsedRealtime() - launchedAt
        Log.i(TAG, "$REPORT menu after ${menuAt - launchedAt} ms, splash gone after $splashMs ms")
        shot("1-menu")
        assertEquals("a fresh install shows best 0", listOf("0"), textArgs("BestText"))

        tap("TouchButton")
        record.await("the touch controls to turn on") { buttonArgs("TouchButton") == listOf(ON) }
        shot("2-menu-touch-on")

        tap("PlayButton")
        awaitScene(GAME)
        record.await("the touch pad to show") { canvasVisible("TouchPad") }
        shot("3-game-touch-pad")

        reportFrameRate()

        tap("TouchPause")
        record.await("the pause text") { visible("PausedText") }
        shot("4-paused")
        tap("TouchPause")
        record.await("the pause text to hide") { !visible("PausedText") }

        listOf("TouchLeft", "TouchLeft", "TouchRotate", "TouchRight", "TouchDown").forEach { tap(it) }
        shot("5-moved")
        val before = textArgs("ScoreText")
        tap("TouchDrop")
        record.await("the hard drop to score (score was $before)") { textArgs("ScoreText") != before }
        shot("6-dropped")

        val drops = dropUntilGameEnds()
        awaitScene(GAME_OVER, timeoutSeconds = 30)
        val score = textArgs("FinalScoreText").single()
        Log.i(TAG, "$REPORT game over after $drops drops: score $score, best ${textArgs("BestText")}")
        shot("7-game-over")
        assertTrue("a game scores ($score)", score.toInt() > 0)

        tap("MenuButton")
        awaitScene(MENU)
        assertEquals("the menu shows the new best", listOf(score), textArgs("BestText"))
        shot("8-menu-best")

        val saves = savesFiles()
        Log.i(TAG, "$REPORT saves on disk: $saves")
        errors += record.engineErrors()
        activity?.close()
        activity = null
        record.reset()

        launch()
        awaitScene(MENU)
        awaitSplash()
        assertEquals("the best survives a restart", listOf(score), textArgs("BestText"))
        assertEquals("the touch setting survives a restart", listOf(ON), buttonArgs("TouchButton"))
        shot("9-menu-after-restart")
        errors += record.engineErrors()

        Log.i(TAG, "$REPORT engine errors: ${errors.size} ${errors.take(5)}")
        assertTrue("no engine errors: $errors", errors.isEmpty())
        Log.i(TAG, "$REPORT PASS")
    }

    @Test
    fun restart_afterPlaySwitchedScenes_staysInTheGameScene() {
        launch()
        awaitScene(MENU)
        awaitSplash()
        tap("PlayButton")
        awaitScene(GAME)

        val played = record.onFrame { it.sceneManager.currentScene }
        record.onFrame { it.pauseActions.restart() }
        record.awaitFrames(count = SETTLE_FRAMES)

        val restored = record.onFrame { it.sceneManager.currentScene }
        assertEquals(GAME, restored?.name)
        assertNotSame("the scene was restored", played, restored)
        assertEquals("no engine errors", emptyList<String>(), record.engineErrors())
        Log.i(TAG, "$REPORT restart PASS")
    }

    private fun reportFrameRate() {
        val rate = probe.measure(warmupMs = 3_000L, measureMs = 15_000L)
        val validity = "valid ${rate.valid} ${rate.invalidReasons}"
        Log.i(TAG, "$REPORT fps %.1f, gles32 %s, %s".format(rate.fps, rate.gles32, validity))
    }

    private fun dropUntilGameEnds(): Int {
        var drops = 0
        while (record.sceneName == GAME && drops < MAX_DROPS) {
            if (visible("TouchDrop")) tap("TouchDrop") else SystemClock.sleep(TAP_GAP_MS)
            drops++
        }
        return drops
    }

    private fun launch() {
        val testApk = instrumentation.context
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack("$DIR/$PACK") },
                readScriptAsset = { _, path -> PlayerFiles(testApk).readAsset("$DIR/$path") },
                onFrame = record::frame,
            )
        }
        ScreenAwake.wake()
        activity = ActivityScenario.launch(PlayerActivity::class.java)
    }

    private fun awaitSplash() =
        record.await("the splash to end", SPLASH_TIMEOUT_SECONDS) {
            record.onFrame { !it.renderer.renderResources.renderers.splash.isShowing } == true
        }

    private fun clearSaves() {
        val saves = File(instrumentation.targetContext.filesDir, "saves")
        saves.walkBottomUp().filter { it.isFile && it.name.startsWith(SLOT) }.forEach { it.delete() }
    }

    private fun savesFiles(): List<String> {
        val filesDir = instrumentation.targetContext.filesDir
        return File(filesDir, "saves").walk()
            .filter { it.isFile }
            .map { "${it.relativeTo(filesDir)} (${it.length()} B)" }
            .toList()
    }

    private fun awaitScene(name: String, timeoutSeconds: Long = LOAD_TIMEOUT_SECONDS) {
        record.await("scene '$name' (now '${record.sceneName}')", timeoutSeconds) { record.sceneName == name }
        record.awaitFrames(count = SETTLE_FRAMES)
    }

    private fun tap(name: String) {
        val (x, y) = record.onFrame { engine -> screenCentre(engine, name) }
            ?: throw AssertionError("no visible '$name' in '${record.sceneName}'")
        val (ox, oy) = viewOrigin()
        val sx = ox + x
        val sy = oy + y
        val down = SystemClock.uptimeMillis()
        inject(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, sx, sy, 0))
        SystemClock.sleep(PRESS_MS)
        inject(MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, sx, sy, 0))
        Log.i(TAG, "$REPORT tap $name at (%.0f, %.0f)".format(sx, sy))
        SystemClock.sleep(TAP_GAP_MS)
    }

    private fun inject(event: MotionEvent) {
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        assertTrue("inject $event", instrumentation.uiAutomation.injectInputEvent(event, true))
        event.recycle()
    }

    private fun viewOrigin(): Pair<Float, Float> {
        val at = IntArray(2)
        checkNotNull(activity).onActivity { a ->
            (a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)).getLocationOnScreen(at)
        }
        return at[0].toFloat() to at[1].toFloat()
    }

    private fun textArgs(name: String): List<String> =
        record.onFrame { engine ->
            find(engine.sceneManager.currentScene, name)?.first?.getComponent<UITextComponent>()?.args?.toList()
        } ?: throw AssertionError("no text '$name' in '${record.sceneName}'")

    private fun buttonArgs(name: String): List<String>? =
        record.onFrame { engine ->
            find(engine.sceneManager.currentScene, name)?.first?.getComponent<UIButtonComponent>()?.labelArgs?.toList()
        }

    private fun visible(name: String): Boolean = record.onFrame { engine ->
        val (obj, canvas) = find(engine.sceneManager.currentScene, name) ?: return@onFrame false
        canvas?.visible != false && obj.getComponent<UIElementComponent>()?.visible == true
    } ?: false

    private fun canvasVisible(name: String): Boolean = record.onFrame { engine ->
        find(engine.sceneManager.currentScene, name)?.first?.getComponent<UICanvasComponent>()?.visible == true
    } ?: false

    private fun screenCentre(engine: Engine, name: String): Pair<Float, Float>? {
        val (obj, canvas) = find(engine.sceneManager.currentScene, name) ?: return null
        val rect = obj.getComponent<UIElementComponent>()?.rect?.takeUnless { it.w <= 0f || it.h <= 0f }
        val scale = canvas?.scale
        return if (rect == null || scale == null) {
            null
        } else {
            (rect.x + rect.w / 2f) * scale to (rect.y + rect.h / 2f) * scale
        }
    }

    private fun find(scene: Scene?, name: String): Pair<GameObject, UICanvasComponent?>? {
        fun walk(o: GameObject, canvas: UICanvasComponent?): Pair<GameObject, UICanvasComponent?>? {
            val here = o.getComponent<UICanvasComponent>() ?: canvas
            if (o.name == name) return o to here
            return o.children.firstNotNullOfOrNull { walk(it, here) }
        }
        return scene?.children?.firstNotNullOfOrNull { walk(it, null) }
    }

    private fun shot(name: String) {
        record.awaitFrames(count = SETTLE_FRAMES)
        Log.i(TAG, "$REPORT ${LogScreenshot.take(SHOT, name)}")
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use {
            it.readBytes().decodeToString()
        }

    private class Record(private val probe: FrameRateProbe) {
        @Volatile var frames = 0

        @Volatile var sceneName: String? = null

        @Volatile private var engine: Engine? = null
        private val tasks = ConcurrentLinkedQueue<() -> Unit>()

        fun frame(frame: EngineGame.Frame) {
            engine = frame.engine
            sceneName = frame.engine.sceneManager.currentScene?.name
            while (true) tasks.poll()?.invoke() ?: break
            probe.frame(frame)
            frames++
        }

        fun <T> onFrame(task: (Engine) -> T): T? {
            val latch = CountDownLatch(1)
            var out: T? = null
            tasks += { out = engine?.let(task); latch.countDown() }
            check(latch.await(FRAME_TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "no frame ran the task (frames: $frames)" }
            return out
        }

        fun engineErrors(): List<String> = engine?.logger?.logs?.toList().orEmpty()
            .filter { it.level == LogLevel.ERROR }.map { it.message }

        fun reset() {
            engine = null
            sceneName = null
            tasks.clear()
        }

        fun release() {
            reset()
            probe.release()
        }

        fun awaitFrames(timeoutSeconds: Long = 60, count: Int = 3) {
            val from = frames
            await("$count frames after $from", timeoutSeconds) { frames >= from + count }
        }

        fun await(what: String, timeoutSeconds: Long = 60, condition: () -> Boolean) {
            val end = System.nanoTime() + timeoutSeconds * 1_000_000_000L
            while (!condition()) {
                check(System.nanoTime() < end) { "timed out waiting for $what (frames: $frames, scene: $sceneName)" }
                Thread.sleep(POLL_MS)
            }
        }
    }

    private companion object {
        const val TAG = PlayerActivity.TAG
        const val REPORT = "[falling-blocks-device]"
        const val SHOT = "[falling-blocks-shot]"
        const val DIR = "falling-blocks"
        const val PACK = "falling-blocks.bin"
        const val SLOT = "falling-blocks"
        const val ON = "@blocks.on"

        const val MENU = "Menu"
        const val GAME = "Game"
        const val GAME_OVER = "GameOver"

        const val LOAD_TIMEOUT_SECONDS = 300L
        const val FRAME_TIMEOUT_SECONDS = 10L
        const val SPLASH_TIMEOUT_SECONDS = 30L
        const val SETTLE_FRAMES = 10
        const val PRESS_MS = 80L
        const val TAP_GAP_MS = 250L
        const val POLL_MS = 20L
        const val MAX_DROPS = 80
    }
}
