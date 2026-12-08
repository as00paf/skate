package com.pafoid.skate.editor.ui.windows.settings

import com.pafoid.skate.editor.assetimport.osm.map.MapSettings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** EDT-71: Editor Settings › Map refuses a tile URL it cannot use, with a translated reason, as MapSettings does. */
class MapSettingsPageTest {
    @Test
    fun tileSettings_AreCheckedLikeTheMapService() {
        val cases = listOf(
            "" to "" to null,
            "ftp://tiles/{z}/{x}/{y}.png" to "© me" to "settings.editor.map.error.scheme",
            "https://tiles/{z}/{x}.png" to "© me" to "settings.editor.map.error.placeholders",
            "https://tiles/{z}/{x}/{y}.png" to " " to "settings.editor.map.error.attribution",
            "https://tiles/{z}/{x}/{y}.png" to "© me" to null,
        )
        for ((input, expected) in cases) {
            val (url, attribution) = input
            assertEquals(expected, mapProblemKey(url, attribution), "$url / $attribution")
            assertEquals(expected == null, MapSettings.validate(url, attribution) == null, "agrees with MapSettings: $url")
        }
        assertNull(mapProblemKey("   ", ""))
    }
}
