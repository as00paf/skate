package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The test APK carries a 4 KiB `game.bin` asset whose byte i is (7i + 3) mod 256. */
@RunWith(AndroidJUnit4::class)
class PlayerFilesTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun openPack_readsTheAssetInPlace_fromTheApkFile() {
        val pack = checkNotNull(PlayerFiles(instrumentation.context).openPack()) { "game.bin is stored in the test APK" }
        pack.use {
            val source = it as FileChannelPackSource
            assertEquals(File(instrumentation.context.packageCodePath), source.file)
            assertEquals(4096L, source.size)
            assertArrayEquals(expected(0, 16), source.read(0, 16))
            assertArrayEquals(expected(4000, 96), source.read(4000, 96))
            assertEquals("only what was asked is read", 112L, source.bytesRead)
        }
    }

    @Test
    fun openPack_isNullWithoutTheAsset() {
        assertNull(PlayerFiles(instrumentation.context).openPack("absent.bin"))
    }

    @Test
    fun saves_areInTheAppsPrivateFiles() {
        val context = instrumentation.targetContext
        assertEquals(File(context.filesDir, "saves/Showcase"), PlayerFiles(context).saves("Showcase"))
    }

    private fun expected(from: Int, length: Int) = ByteArray(length) { ((7 * (from + it) + 3) % 256).toByte() }
}
