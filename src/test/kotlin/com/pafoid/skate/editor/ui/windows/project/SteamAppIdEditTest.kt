package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.engine.platform.SteamSettings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** EDT-146: the Steam App ID field only publishes whole numbers (or blank); a typo keeps the saved ID. */
class SteamAppIdEditTest {
    private val saved = SteamSettings(enabled = true, appId = 480)

    @Test
    fun aWholeNumber_SetsTheId_AndBlankClearsIt() {
        assertEquals(1234560L, appIdEdit(saved, " 1234560 ")?.appId)
        assertEquals(0L, appIdEdit(saved, "")?.appId)
    }

    @Test
    fun whatTheDecimalFilterLetsThrough_PublishesNothing() {
        for (typo in listOf("1.5", "+480", "-1", "48*0", "4/80", "99999999999999999999")) {
            assertNull(appIdEdit(saved, typo), typo)
        }
    }

    @Test
    fun theSameId_PublishesNothing() {
        assertNull(appIdEdit(saved, "480"))
    }
}
