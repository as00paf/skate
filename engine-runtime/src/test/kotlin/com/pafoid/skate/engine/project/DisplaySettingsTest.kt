package com.pafoid.skate.engine.project

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DisplaySettingsTest {
    private val serializer = Serializer()

    private fun project() =
        Project(name = "Game", projectPath = "Game.skateproject", defaultScene = "", scenesPath = emptyList())

    @Test
    fun AFixedAspect_SurvivesTheProjectFileRoundTrip() {
        val project = project().apply { display = DisplaySettings(AspectMode.FIXED, 21f / 9f, "#102030") }

        val read = serializer.decodeFile<Project>(FileKind.PROJECT, serializer.encodeFile(FileKind.PROJECT, project))

        assertEquals(DisplaySettings(AspectMode.FIXED, 21f / 9f, "#102030"), read.display)
    }

    @Test
    fun AProjectWithoutTheSetting_IsAdaptive() {
        val json = serializer.encodeFile(FileKind.PROJECT, project())
            .replace(Regex(""""display"\s*:\s*\{[^}]*},?"""), "")

        val read = serializer.decodeFile<Project>(FileKind.PROJECT, json)

        assertEquals(DisplaySettings(), read.display)
        assertEquals(0f, read.display.lockedAspect)
    }

    @Test
    fun LockedAspect_IsTheRatioOnlyWhenFixedAndUsable() {
        assertEquals(0f, DisplaySettings(AspectMode.ADAPTIVE, 4f / 3f).lockedAspect)
        assertEquals(4f / 3f, DisplaySettings(AspectMode.FIXED, 4f / 3f).lockedAspect)
        assertEquals(0f, DisplaySettings(AspectMode.FIXED, 0f).lockedAspect)
        assertEquals(0f, DisplaySettings(AspectMode.FIXED, Float.NaN).lockedAspect)
    }

    @Test
    fun ParseAspect_TakesRatiosAndDecimals() {
        assertEquals(16f / 9f, DisplaySettings.parseAspect("16:9"))
        assertEquals(21f / 9f, DisplaySettings.parseAspect(" 21 / 9 "))
        assertEquals(4f / 3f, DisplaySettings.parseAspect("4x3"))
        assertEquals(1.5f, DisplaySettings.parseAspect("1.5"))
        assertNull(DisplaySettings.parseAspect("16:0"))
        assertNull(DisplaySettings.parseAspect("-1"))
        assertNull(DisplaySettings.parseAspect("wide"))
    }

    @Test
    fun BarColor_ParsesHex_AndFallsBackToBlack() {
        assertArrayEquals(floatArrayOf(1f, 0f, 51f / 255f, 1f), DisplaySettings(barColor = "#FF0033").barRgba())
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f), DisplaySettings(barColor = "red").barRgba())
        assertEquals("#A0B0C0", DisplaySettings.normalizeColor("a0b0c0"))
        assertNull(DisplaySettings.normalizeColor("#abc"))
    }
}
