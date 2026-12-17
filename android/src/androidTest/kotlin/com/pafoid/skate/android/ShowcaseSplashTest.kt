package com.pafoid.skate.android

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/**
 * The player shows the project's splash over its first frames: the FeatureShowcase pack carries the
 * engine's splash (its project names none) for 2 s. The test takes a screenshot while the splash shows and logs it as
 * JPEG base64 lines under [SHOT_TAG], so the device lane's logcat carries it off the device.
 */
@RunWith(AndroidJUnit4::class)
class ShowcaseSplashTest {
    private lateinit var scenario: ActivityScenario<PlayerActivity>

    @Volatile private var frames = 0

    @Volatile private var firstFrameSplash: Boolean? = null

    @Volatile private var splashShowing = false

    @Before
    fun setUp() {
        val testApk = InstrumentationRegistry.getInstrumentation().context
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack(PACK) },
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
        val showing = frame.engine.renderer.renderResources.renderers.splash.isShowing
        if (firstFrameSplash == null) firstFrameSplash = showing
        splashShowing = showing
        frames++
    }

    @Test
    fun theSplashCoversTheFirstFrames_thenTheGameRuns() {
        await("the first frame", LOAD_TIMEOUT_SECONDS) { frames > 0 }
        assertNotNull(firstFrameSplash)
        assertTrue("the first frame shows the project's splash", firstFrameSplash == true)
        // Let the splash fade in, then capture the screen while it still shows
        Thread.sleep(SHOT_DELAY_MS)
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val stillShowing = splashShowing
        shot?.let(::logShot)
        assertTrue("the splash still shows ${SHOT_DELAY_MS} ms in", stillShowing)

        await("the splash to end", SPLASH_TIMEOUT_SECONDS) { !splashShowing }
        val from = frames
        await("frames after the splash", 30) { frames >= from + 3 }
        assertFalse("the splash ended", splashShowing)
    }

    /** A small JPEG of the screen in base64 lines: logcat drops long lines and floods on big images. */
    private fun logShot(bitmap: Bitmap) {
        val width = SHOT_WIDTH
        val height = (bitmap.height.toLong() * width / bitmap.width).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val jpeg = ByteArrayOutputStream().use { out ->
            small.compress(Bitmap.CompressFormat.JPEG, 75, out)
            out.toByteArray()
        }
        val text = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        Log.i(SHOT_TAG, "BEGIN ${width}x$height ${jpeg.size} bytes")
        text.chunked(LINE).forEach { Log.i(SHOT_TAG, it) }
        Log.i(SHOT_TAG, "END")
    }

    private fun await(what: String, timeoutSeconds: Long, condition: () -> Boolean) {
        val end = System.nanoTime() + timeoutSeconds * 1_000_000_000L
        while (!condition()) {
            check(System.nanoTime() < end) { "timed out waiting for $what (frames: $frames)" }
            Thread.sleep(10)
        }
    }

    private companion object {
        const val PACK = "showcase.bin"
        const val SHOT_TAG = "SkateSplashShot"
        const val LOAD_TIMEOUT_SECONDS = 300L
        const val SPLASH_TIMEOUT_SECONDS = 15L
        const val SHOT_DELAY_MS = 700L
        const val SHOT_WIDTH = 360
        const val LINE = 900
    }
}
