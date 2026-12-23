package com.pafoid.skate.android

import android.net.Uri
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.video.PublishedVideo
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.PauseSource
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.replay.ReplayScreen
import com.pafoid.skate.engine.ui.replay.ReplayVideoStage
import com.pafoid.skate.engine.ui.replay.ReplayVideoState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ReplayExportDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val exported = CompletableFuture<PublishedVideo>()
    private var activity: ActivityScenario<PlayerActivity>? = null
    private var stage: ReplayVideoStage? = null
    private var waitingSince = System.nanoTime()
    private var reportedAt = 0L
    private var waitedFrames = 0
    private val steps = ArrayDeque<(Engine) -> Boolean>(
        listOf(::startRecording, ::pauseOnceRecorded, ::openReplay, ::openPresets, ::choosePreset, ::followExport),
    )

    @After
    fun tearDown() {
        runCatching { activity?.close() }
        PlayerActivity.gameFactory = { EngineGame() }
        if (activity != null) DeviceState.awaitSilence()
        val video = runCatching { exported.getNow(null) }.getOrNull() ?: return
        context.contentResolver.delete(Uri.parse(video.uri.toString()), null)
    }

    @Test
    fun theShowcasesReplay_isExportedWithItsSound_fromThePauseMenu() {
        val reason = DeviceState.notFree()
        assumeTrue("the device is not free: $reason", reason == null)
        val testApk = InstrumentationRegistry.getInstrumentation().context
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack(PACK) },
                readScriptAsset = { _, path -> PlayerFiles(testApk).readAsset(path) },
                onFrame = ::frame,
            )
        }
        ScreenAwake.wake()
        activity = ActivityScenario.launch(PlayerActivity::class.java)

        val check = VideoFileCheck(exported.get(TIMEOUT_MINUTES, TimeUnit.MINUTES))
        val frames = check.video.timesUs.size
        val seconds = frames.toDouble() / PRESET.fps
        val sound = check.sound()
        report("$frames frames, ${check.bytes} B, sound peak ${sound.peak} over ${sound.seconds} s")
        assertTrue("$seconds s of video", seconds in RECORDED_SECONDS - 0.5..RECORDED_SECONDS + 1.5)
        assertTrue("the showcase is heard: peak ${sound.peak}", sound.peak > MIN_PEAK)
        assertEquals("sound length", seconds, sound.seconds, 0.1)
        val colours = HashSet<Int>()
        val shot = check.frame(frames / 2)
        for (y in 0 until shot.height step 8) for (x in 0 until shot.width step 8) colours += shot.getPixel(x, y)
        assertTrue("the video shows the scene: ${colours.size} colours", colours.size > MIN_COLOURS)
    }

    private fun frame(frame: EngineGame.Frame) {
        if (exported.isDone) return
        val step = steps.firstOrNull() ?: return
        runCatching { if (step(frame.engine)) nextStep() else waitFor(frame.engine) }
            .onFailure(exported::completeExceptionally)
    }

    private fun nextStep() {
        steps.removeFirst()
        waitingSince = System.nanoTime()
        waitedFrames = 0
    }

    private fun waitFor(engine: Engine) {
        val now = System.nanoTime()
        waitedFrames++
        if (now - reportedAt >= TimeUnit.SECONDS.toNanos(REPORT_SECONDS)) {
            reportedAt = now
            report(progress(engine, now))
        }
        val exporting = engine.replayVideo.state is ReplayVideoState.Running
        val stuck = !exporting && now - waitingSince >= TimeUnit.MINUTES.toNanos(STEP_MINUTES)
        check(!stuck) { "a step did not finish: ${progress(engine, now)}" }
    }

    private fun progress(engine: Engine, now: Long): String {
        val buffer = recording(engine).recorder?.buffer
        return "${steps.size} steps left, $waitedFrames frames in ${(now - waitingSince) / 1_000_000} ms, " +
            "splash ${engine.renderer.renderResources.renderers.splash.isShowing}, " +
            "recorded ${buffer?.run { endTime - startTime }} s, " +
            "kept ${buffer?.frameCount} of ${buffer?.nextFrame} frames, " +
            "menu ${engine.systemManager.getSystem<PauseMenuSystem>()?.isOpen}, export ${engine.replayVideo.state}"
    }

    private fun startRecording(engine: Engine): Boolean {
        if (engine.renderer.renderResources.renderers.splash.isShowing) return false
        val scene = checkNotNull(engine.sceneManager.currentScene)
        if (scene.getComponent<ReplayComponent>() == null) scene.addComponent(ReplayComponent(seconds = BUFFER_SECONDS))
        recording(engine).init(scene)
        return true
    }

    private fun pauseOnceRecorded(engine: Engine): Boolean {
        val recorded = recording(engine).playback()?.let { it.endTime - it.startTime } ?: 0.0
        val enough = recorded >= RECORDED_SECONDS
        if (enough) engine.requestPause(PauseSource.BACK)
        return enough
    }

    private fun openReplay(engine: Engine): Boolean =
        press(engine.systemManager.getSystem<PauseMenuSystem>()?.menu, PauseMenu.REPLAY)

    private fun openPresets(engine: Engine): Boolean {
        if (!press(replayScreen(engine), ReplayScreen.EXPORT)) return false
        assertTrue("the player can export videos", engine.replayVideo.isAvailable)
        return true
    }

    private fun choosePreset(engine: Engine): Boolean = press(replayScreen(engine), ReplayScreen.presetButton(PRESET))

    private fun followExport(engine: Engine): Boolean = when (val state = engine.replayVideo.state) {
        is ReplayVideoState.Running -> false.also { reportStage(state.stage) }
        is ReplayVideoState.Saved -> exported.complete(state.video)
        else -> error("the export ended with $state")
    }

    private fun reportStage(now: ReplayVideoStage) {
        if (now != stage) report("stage $now at ${System.nanoTime() / 1_000_000} ms")
        stage = now
    }

    private fun recording(engine: Engine): SceneReplaySystem =
        checkNotNull(engine.systemManager.getSystem<SceneReplaySystem>())

    private fun replayScreen(engine: Engine): GameObject? =
        engine.sceneManager.currentScene?.children?.firstOrNull { it.name == ReplayScreen.NAME }

    private fun press(root: GameObject?, name: String): Boolean {
        val click = root?.let { PauseMenu.find(it, name) }?.getComponent<UIButtonComponent>()?.onClick ?: return false
        report("press $name")
        click()
        return true
    }

    private fun report(text: String) {
        Log.i(PlayerActivity.TAG, "[video-export] $text")
    }

    private companion object {
        const val PACK = "showcase.bin"
        const val BUFFER_SECONDS = 20f
        const val RECORDED_SECONDS = 3.0
        const val TIMEOUT_MINUTES = 25L
        const val STEP_MINUTES = 3L
        const val REPORT_SECONDS = 10L
        const val MIN_COLOURS = 64
        const val MIN_PEAK = 300
        val PRESET = VideoPreset.SHARE
    }
}
