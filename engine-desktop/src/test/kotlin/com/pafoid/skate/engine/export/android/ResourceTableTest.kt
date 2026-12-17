package com.pafoid.skate.engine.export.android

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ResourceTableTest {

    /** The release player template's resources.arsc (AGP 8.13): its resource paths are shortened. */
    private val release = checkNotNull(javaClass.getResourceAsStream("/export/android/player-release.arsc")).use { it.readBytes() }

    @Test
    fun FilePaths_ReleaseTable_GivesEachDensitysShortenedIcon() {
        assertEquals(
            listOf("res/9w.png", "res/yn.png", "res/FS.png", "res/RJ.png", "res/o-.png"),
            ResourceTable.filePaths(release, "mipmap", "ic_launcher"),
        )
    }

    @Test
    fun FilePaths_UnknownTypeOrName_IsEmpty() {
        assertTrue(ResourceTable.filePaths(release, "mipmap", "ic_launcher_round").isEmpty())
        assertTrue(ResourceTable.filePaths(release, "drawable", "ic_launcher").isEmpty())
    }

    @Test
    fun FilePaths_NotATable_Fails() {
        assertFailsWith<IOException> { ResourceTable.filePaths(ByteArray(40), "mipmap", "ic_launcher") }
        assertFailsWith<IOException> { ResourceTable.filePaths(release.copyOf(200), "mipmap", "ic_launcher") }
    }
}
