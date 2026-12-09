package com.pafoid.skate.android

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** AND-1 (AND-0 toolchain check) on the emulator or a device: GL ES 3.2 and the physics natives. */
@RunWith(AndroidJUnit4::class)
class DeviceToolchainTest {
    @Test
    fun glesContext_reportsVersion3_2OrNewer() {
        val info = EglProbe.probe()
        Log.i(PlayerActivity.TAG, "GL ES probe: $info")
        val version = info.parsed
        assertNotNull("not a GL ES version string: $info", version)
        assertTrue("the device reports GL ES $version, the engine needs ${GlesVersion.REQUIRED}: $info",
            version!! >= GlesVersion.REQUIRED)
    }

    @Test
    fun physicsNatives_loadFromTheApk() {
        // The names NativeLibrarySpec gives them: on Android, NativeLibraryLoader loads them with System.loadLibrary
        System.loadLibrary("bulletjme")
        System.loadLibrary("joltjni")
    }
}
