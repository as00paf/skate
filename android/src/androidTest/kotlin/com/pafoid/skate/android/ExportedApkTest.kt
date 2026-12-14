package com.pafoid.skate.android

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The FeatureShowcase exported as its own APK installs and plays: the build assembles `showcase-export.apk` from the
 * player's debug APK (the template) and the showcase pack with `ApkAssembler` (package id, label, version, the
 * scripts' dex, zipalign, the debug keystore), and the test APK carries it. Installed through the shell (as
 * `adb install` does), it reports the export's version, launches, logs its scene playing and keeps running.
 */
@RunWith(AndroidJUnit4::class)
class ExportedApkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Before
    fun removeLeftover() {
        shell("pm uninstall $PACKAGE")
    }

    @After
    fun uninstall() {
        shell("am force-stop $PACKAGE")
        shell("pm uninstall $PACKAGE")
    }

    @Test
    fun exportedShowcase_installsLaunchesAndPlays() {
        val installed = install()
        assertTrue("pm install: $installed", installed.trim().endsWith("Success"))

        val info = shell("dumpsys package $PACKAGE")
        assertTrue("the export's version code (dumpsys: ${info.take(MAX_LOG)})", "versionCode=$VERSION_CODE " in info)
        assertTrue("the export's version name", "versionName=$VERSION_NAME" in info)

        shell("logcat -c")
        val started = shell("am start -W -n $PACKAGE/$ACTIVITY")
        // A cold emulator often answers `Status: timeout`; the pid and the play log below are what count
        assertTrue("am start: $started", AmStart.launched(started))
        val pid = awaitPid()

        // The player logs this line once the pack's default scene has loaded and the game loop starts
        val playing = awaitLog(pid) { "${EngineGame.PLAYING_LOG} '$SCENE'" in it }
        assertTrue("the exported game plays its scene (log: ${logOf(pid).takeLast(MAX_LOG)})", playing)

        SystemClock.sleep(RUNNING_CHECK_MILLIS)
        assertEquals("the game is still running ${RUNNING_CHECK_MILLIS / 1000} s later", pid, shell("pidof $PACKAGE").trim())
        val log = logOf(pid)
        assertFalse("no crash (log: ${log.takeLast(MAX_LOG)})", "FATAL EXCEPTION" in log)
        SCRIPT_ERRORS.forEach { error -> assertFalse("no '$error' (log: ${log.takeLast(MAX_LOG)})", error in log) }
    }

    /** `pm install -S <size>` reading the APK from stdin, as `adb install` streams it. */
    private fun install(): String {
        val size = instrumentation.context.assets.openFd(EXPORTED_APK).use { it.length }
        val (stdout, stdin, stderr) = instrumentation.uiAutomation.executeShellCommandRwe("pm install -S $size")
        ParcelFileDescriptor.AutoCloseOutputStream(stdin).use { out ->
            instrumentation.context.assets.open(EXPORTED_APK).use { it.copyTo(out, BUFFER) }
        }
        val err = ParcelFileDescriptor.AutoCloseInputStream(stderr).use { it.readBytes().decodeToString() }
        return ParcelFileDescriptor.AutoCloseInputStream(stdout).use { it.readBytes().decodeToString() } + err
    }

    private fun awaitPid(): String {
        val deadline = SystemClock.uptimeMillis() + START_TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            shell("pidof $PACKAGE").trim().takeIf { it.isNotEmpty() }?.let { return it }
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("$PACKAGE did not start within ${START_TIMEOUT_MILLIS / 1000} s")
    }

    private fun awaitLog(pid: String, found: (String) -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + LOAD_TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            if (found(logOf(pid))) return true
            if (shell("pidof $PACKAGE").trim() != pid) return false
            SystemClock.sleep(POLL_MILLIS)
        }
        return false
    }

    private fun logOf(pid: String): String = shell("logcat -d --pid=$pid")

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use {
            it.readBytes().decodeToString()
        }

    private companion object {
        /** As the build's `showcaseApk` task names it. */
        const val EXPORTED_APK = "showcase-export.apk"
        const val PACKAGE = "com.skate.featureshowcase.test"
        const val VERSION_CODE = 10203
        const val VERSION_NAME = "1.2.3"
        const val ACTIVITY = "com.pafoid.skate.android.PlayerActivity"
        const val SCENE = "FeatureShowcase"

        /** What `PrecompiledKotlinScriptHost` reports when a script's class or dex is missing. */
        val SCRIPT_ERRORS = listOf("was not precompiled", "Precompiled script", "Cannot load precompiled script")

        /** `am start -W` may return before the process exists on a cold emulator. */
        const val START_TIMEOUT_MILLIS = 120_000L
        /** The showcase loads its scene, terrain and textures first; a cold emulator is slow (ShowcasePlayerTest). */
        const val LOAD_TIMEOUT_MILLIS = 300_000L
        const val RUNNING_CHECK_MILLIS = 10_000L
        const val POLL_MILLIS = 500L
        const val BUFFER = 1 shl 16
        const val MAX_LOG = 4000
    }
}
