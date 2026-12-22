package com.pafoid.skate.engine.assets.video

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File
import java.time.LocalDateTime

class VideoNamesTest {
    private val time = LocalDateTime.of(2026, 3, 4, 5, 6, 7)

    @Test
    fun GameFolder_KeepsAnOrdinaryName() {
        listOf("CrashBang!", "Skate 3", "Été à Montréal", "スケート", "Console").forEach {
            assertEquals(it, gameFolderName(it))
        }
    }

    @Test
    fun GameFolder_ReplacesWhatWindowsForbids() {
        assertEquals("Skate The Return Part 2", gameFolderName("Skate: The Return?/Part*2|"))
        assertEquals("a b c", gameFolderName("a\u0000b\nc"))
        assertEquals("Skate", gameFolderName("Skate. . ."))
        assertEquals("evil gpj.exe", gameFolderName("evil\u202Egpj.exe"))
    }

    @Test
    fun GameFolder_IsNeverEmptyOrAPathOutside() {
        listOf("", "   ", ".", "..", "...", "/", "\\", "???", "\uD83D").forEach {
            assertEquals("Game", gameFolderName(it), it)
        }
        listOf("../../x", "..\\..\\x", "C:\\x", "/etc/x", "\\\\server\\x").forEach {
            val name = gameFolderName(it)
            assertTrue(name.none { c -> c in "/\\:" } && !name.startsWith("."), "$it became $name")
            assertEquals(File("root").absoluteFile, File(File("root").absoluteFile, name).normalize().parentFile)
        }
    }

    @Test
    fun GameFolder_IsNeverAWindowsDevice() {
        listOf("CON", "nul", "Com1", "LPT9", "COM²", "aux.game", "CON .x", "CONOUT$").forEach {
            assertEquals("_$it", gameFolderName(it))
        }
    }

    @Test
    fun GameFolder_IsCutWithoutSplittingACharacterOrEndingInASpace() {
        assertEquals(64, gameFolderName("a".repeat(300)).length)
        assertEquals("a".repeat(63), gameFolderName("a".repeat(63) + "\uD83D\uDEF9"))
        assertEquals("a".repeat(63), gameFolderName("a".repeat(63) + " b"))
    }

    @Test
    fun FileName_IsPlainAsciiWithTheLocalTime() {
        assertEquals(
            "crashbang_ete-a-montreal_2026-03-04_05-06-07.avi",
            videoFileName("CrashBang!", "Été à Montréal", "avi", time),
        )
        assertEquals("game_2026-03-04_05-06-07.mp4", videoFileName("スケート", "..", "mp4", time))
        assertEquals("skate_x-y_2026-03-04_05-06-07.mp4", videoFileName("Skate", "../../x\\y", "mp4", time))
    }

    @Test
    fun Extension_CannotCarryAPath() {
        listOf("", "/../x", "mp4.exe", "a/b", "MP4").forEach {
            assertThrows<IllegalArgumentException>(it) { videoFileName("Skate", "Park", it, time) }
        }
    }

    @Test
    fun Pattern_MatchesOwnNamesOnly() {
        val pattern = videoNamePattern("Skate")
        val names = listOf("Park", "").flatMap { numberedNames(videoFileName("Skate", it, "mp4", time)).take(3) }
        assertTrue(names.all(pattern::matches), names.toString())
        listOf("holiday.mp4", "skate.mp4", "other_park_2026-03-04_05-06-07.mp4").forEach {
            assertFalse(pattern.matches(it), it)
        }
    }
}
