package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.assets.serialization.Serializer
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** NET-11: the project's Steam setup, its checks and edits, and steam_appid.txt. */
class SteamSettingsTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun Defaults_AreOffWithNoIssues() {
        val settings = SteamSettings()
        assertFalse(settings.startsSteam)
        assertEquals(emptyList(), settings.issues())
    }

    @Test
    fun Issues_ReportAMissingAppIdAndBadAchievementNames() {
        assertEquals(listOf(SteamSettingsIssue.APP_ID_INVALID), SteamSettings(enabled = true).issues())
        assertEquals(listOf(SteamSettingsIssue.APP_ID_INVALID), SteamSettings(enabled = true, appId = 1L shl 32).issues())
        val bad = SteamSettings(achievements = listOf(SteamAchievement("OK_1"), SteamAchievement("bad name"), SteamAchievement("OK_1")))
        assertEquals(listOf(SteamSettingsIssue.ACHIEVEMENT_ID_INVALID, SteamSettingsIssue.ACHIEVEMENT_ID_DUPLICATE), bad.issues())
        assertTrue(SteamSettings(enabled = true, appId = 480).startsSteam)
    }

    @Test
    fun AppIdText_IsReadOrCleared() {
        assertEquals(480L, SteamSettings().withAppId(" 480 ").appId)
        assertEquals(0L, SteamSettings(appId = 480).withAppId("").appId)
        assertEquals(0L, SteamSettings(appId = 480).withAppId("abc").appId)
    }

    @Test
    fun AchievementEdits_AddRenameAndRemove() {
        val added = SteamSettings().withAchievementAdded().withAchievementAdded()
        assertEquals(listOf("ACHIEVEMENT_1", "ACHIEVEMENT_2"), added.achievements.map { it.id })
        val renamed = added.withAchievement(0, " FIRST_KICKFLIP ", "Land a kickflip")
        assertEquals(SteamAchievement("FIRST_KICKFLIP", "Land a kickflip"), renamed.achievements[0])
        assertEquals("ACHIEVEMENT_1", renamed.withAchievementAdded().achievements.last().id)
        assertEquals(listOf("ACHIEVEMENT_2"), renamed.withoutAchievement(0).achievements.map { it.id })
        assertEquals(renamed, renamed.withoutAchievement(5).withAchievement(-1, "X", ""))
    }

    @Test
    fun Settings_RoundTrip_AndOldFilesGetTheDefaults() {
        val serializer = Serializer()
        val settings = SteamSettings(true, 480, listOf(SteamAchievement("A", "note")))
        assertEquals(settings, serializer.decode<SteamSettings>(serializer.encode(settings)))
        assertEquals(SteamSettings(), serializer.decode<SteamSettings>("{}"))
    }

    @Test
    fun AppIdFile_IsWrittenOnlyForAValidIdAndWhenItDiffers() {
        val file = File(dir, SteamAppIdFile.NAME)
        assertFalse(SteamAppIdFile.ensure(dir, 0))
        assertFalse(file.exists())

        assertTrue(SteamAppIdFile.ensure(dir, 480))
        assertEquals("480", file.readText())
        val stamp = file.lastModified()
        file.setLastModified(stamp - 10_000)
        assertTrue(SteamAppIdFile.ensure(dir, 480))
        assertEquals(stamp - 10_000, file.lastModified())

        assertTrue(SteamAppIdFile.ensure(dir, 12345))
        assertEquals("12345", file.readText())
    }

    /** NET-14: a working folder that cannot take the file gives a warning naming the folder and the app ID. */
    @Test
    fun AppIdFile_UnwritableFolder_GivesAWarning() {
        val notAFolder = File(dir, "plain-file").apply { writeText("x") }
        val warning = SteamAppIdFile.ensureOrWarning(notAFolder, 480)
        assertTrue(warning != null && "480" in warning && notAFolder.absolutePath in warning, warning)
        assertEquals(null, SteamAppIdFile.ensureOrWarning(dir, 480))
    }
}
