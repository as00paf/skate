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
 * scripts' dex, zipalign, the debug keystore), and the test APK carries it.
 */
@RunWith(AndroidJUnit4::class)
class ExportedApkTest : ExportedGameTest("showcase-export.apk", "com.skate.featureshowcase.test", 10203, "1.2.3")

/**
 * An exported game the test APK carries as the asset [apkAsset]. Installed through the shell (as `adb install` does),
 * it reports the export's version, launches, logs its scene playing and keeps running.
 */
abstract class ExportedGameTest(
    private val apkAsset: String,
    private val packageId: String,
    private val versionCode: Int,
    private val versionName: String,
) {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Before
    fun removeLeftover() {
        shell("pm uninstall $packageId")
    }

    @After
    fun uninstall() {
        shell("am force-stop $packageId")
        shell("pm uninstall $packageId")
    }

    @Test
    fun exportedShowcase_installsLaunchesAndPlays() {
        val installed = install()
        assertTrue("pm install: $installed", installed.trim().endsWith("Success"))

        val info = shell("dumpsys package $packageId")
        assertTrue("the export's version code (dumpsys: ${info.take(MAX_LOG)})", "versionCode=$versionCode " in info)
        assertTrue("the export's version name", "versionName=$versionName" in info)

        shell("logcat -c")
        val started = shell("am start -W -n $packageId/$ACTIVITY")
        // A cold emulator often answers `Status: timeout`; the pid and the play log below are what count
        assertTrue("am start: $started", AmStart.launched(started))
        val pid = awaitPid()

        // The player logs this line once the pack's default scene has loaded and the game loop starts
        val playing = awaitLog(pid) { "${EngineGame.PLAYING_LOG} '$SCENE'" in it }
        assertTrue("the exported game plays its scene (log: ${logOf(pid).takeLast(MAX_LOG)})", playing)

        SystemClock.sleep(RUNNING_CHECK_MILLIS)
        assertEquals("the game is still running ${RUNNING_CHECK_MILLIS / 1000} s later", pid, shell("pidof $packageId").trim())
        val log = logOf(pid)
        assertFalse("no crash (log: ${log.takeLast(MAX_LOG)})", "FATAL EXCEPTION" in log)
        SCRIPT_ERRORS.forEach { error -> assertFalse("no '$error' (log: ${log.takeLast(MAX_LOG)})", error in log) }
    }

    /** `pm install -S <size>` reading the APK from stdin, as `adb install` streams it. */
    private fun install(): String {
        val size = instrumentation.context.assets.openFd(apkAsset).use { it.length }
        val (stdout, stdin, stderr) = instrumentation.uiAutomation.executeShellCommandRwe("pm install -S $size")
        ParcelFileDescriptor.AutoCloseOutputStream(stdin).use { out ->
            instrumentation.context.assets.open(apkAsset).use { it.copyTo(out, BUFFER) }
        }
        val err = ParcelFileDescriptor.AutoCloseInputStream(stderr).use { it.readBytes().decodeToString() }
        return ParcelFileDescriptor.AutoCloseInputStream(stdout).use { it.readBytes().decodeToString() } + err
    }

    private fun awaitPid(): String {
        val deadline = SystemClock.uptimeMillis() + START_TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            shell("pidof $packageId").trim().takeIf { it.isNotEmpty() }?.let { return it }
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("$packageId did not start within ${START_TIMEOUT_MILLIS / 1000} s")
    }

    private fun awaitLog(pid: String, found: (String) -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + LOAD_TIMEOUT_MILLIS
        while (SystemClock.uptimeMillis() < deadline) {
            if (found(logOf(pid))) return true
            if (shell("pidof $packageId").trim() != pid) return false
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
