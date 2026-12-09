package com.pafoid.skate.android

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.physics3d.native.NativeLibrarySpec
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
    fun physicsNatives_loadFromTheApkThroughNativeLibraryLoader() {
        // PHY-62: the engine's own loader, on its Android branch (System.loadLibrary by name, nothing extracted)
        assertTrue("ART not detected", NativeLibraryLoader.isAndroidRuntime())
        for (spec in listOf(NativeLibrarySpec.BULLET, NativeLibrarySpec.JOLT)) {
            val loaded = NativeLibraryLoader(spec = spec).loadNativeLibrary()
            assertTrue("${spec.name}: ${NativeLibraryLoader.failureOf(spec.name)}", loaded)
        }
    }
}
