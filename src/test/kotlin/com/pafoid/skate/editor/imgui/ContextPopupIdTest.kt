package com.pafoid.skate.editor.imgui

import com.pafoid.skate.architecture.MainSources
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ContextPopupIdTest {
    @Test
    fun ContextPopupId_IsNeverEmpty() {
        assertTrue(contextPopupId("x").isNotEmpty())
        assertTrue(contextPopupId("x", 3).isNotEmpty())
    }

    @Test
    fun ContextPopupId_DiffersPerKey() {
        assertNotEquals(contextPopupId("hierarchy", 1), contextPopupId("hierarchy", 2))
        assertEquals(contextPopupId("hierarchy", 1), contextPopupId("hierarchy", 1))
    }

    @Test
    fun RightClickMenus_AreAllOpenedThroughContextMenu() {
        val callers = MainSources.files().filter { "beginPopupContext" in it.readText() }.map { it.name }.toList()
        assertEquals(listOf("ContextMenu.kt"), callers, "Use ContextMenu, so that Escape closes the menu")
    }
}
