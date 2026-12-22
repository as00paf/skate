package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.DefaultDockLayout.Zone
import com.pafoid.skate.editor.ui.windows.scripting.ScriptEditorWindow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class DefaultDockLayoutTest {
    @Test
    fun DockLayout_Placement_DocksBelowProperties() {
        assertEquals(Zone.RIGHT_LOWER, DefaultDockLayout.zoneOf("window.placement"))
    }

    @Test
    fun DockLayout_CoreWindows_AreInExpectedZones() {
        assertEquals(Zone.LEFT, DefaultDockLayout.zoneOf("window.hierarchy"))
        assertEquals(Zone.CENTER, DefaultDockLayout.zoneOf("window.game_viewport"))
        assertEquals(Zone.RIGHT, DefaultDockLayout.zoneOf("window.properties"))
        assertEquals(Zone.BOTTOM, DefaultDockLayout.zoneOf("window.asset_browser"))
        assertEquals(Zone.BOTTOM, DefaultDockLayout.zoneOf("window.console"))
    }

    @Test
    fun DockLayout_ScriptEditor_IsADefaultBottomTab() {
        // The centre node has no tab bar, so the script editor must not dock there.
        assertEquals(Zone.BOTTOM, DefaultDockLayout.zoneOf("window.script_editor"))
        val src = File("src/main/kotlin/com/pafoid/skate/editor/ui/windows/scripting/ScriptEditorWindow.kt").readText()
        assertEquals("window.script_editor", ScriptEditorWindow.NAME)
        assertTrue(src.contains("EditorWindow(NAME, true)"), "open by default")
    }

    @Test
    fun DockLayout_RenderGraph_IsADefaultBackgroundTabNextToConsole() {
        assertEquals(Zone.BOTTOM, DefaultDockLayout.zoneOf("window.render_graph"))
        assertEquals(DefaultDockLayout.zoneOf("window.console"), DefaultDockLayout.zoneOf("window.render_graph"))
        assertTrue("window.console" in DefaultDockLayout.ACTIVE_TABS)
        assertTrue("window.render_graph" !in DefaultDockLayout.ACTIVE_TABS)
        val src = File("src/main/kotlin/com/pafoid/skate/editor/ui/windows/rendergraph/RenderGraphWindow.kt").readText()
        assertTrue(src.contains("EditorWindow(NAME, true)") && src.contains("const val NAME = \"window.render_graph\""))
    }

    @Test
    fun DockLayout_ActiveTabs_AreDockedWindows() {
        DefaultDockLayout.ACTIVE_TABS.forEach { assertTrue(DefaultDockLayout.zoneOf(it) != null, "$it has no dock zone") }
    }

    @Test
    fun DockLayout_DialogsStayFloating() {
        assertNull(DefaultDockLayout.zoneOf("window.project_wizard"))
        assertNull(DefaultDockLayout.zoneOf("window.editor_settings"))
    }

    @Test
    fun DockLayout_DefaultWindows_AllHaveAZone() {
        val src = File("src/main/kotlin/com/pafoid/skate/editor/ui/windows")
        val defaults = src.walkTopDown().filter { it.extension == "kt" }
            .flatMap { Regex("EditorWindow\\(\"(window\\.[a-z_]+)\", true\\)").findAll(it.readText()).map { m -> m.groupValues[1] } }
            .toList()
        assertTrue(defaults.isNotEmpty())
        defaults.forEach { assertTrue(DefaultDockLayout.zoneOf(it) != null, "$it has no dock zone") }
    }

    @Test
    fun DockLayout_CategorizedToolWindows_AllHaveAZone() {
        val floating = setOf("window.editor_settings", "window.project_settings", "window.keybindings")
        val categorized = Regex(""""(window\.[a-z_]+)" to [A-Z]+""")
            .findAll(File("src/main/kotlin/com/pafoid/skate/editor/imgui/WindowCategory.kt").readText())
            .map { it.groupValues[1] }.toList()
        assertTrue(categorized.size > 10)
        (categorized - floating).forEach { assertTrue(DefaultDockLayout.zoneOf(it) != null, "$it has no dock zone") }
        assertEquals(Zone.BOTTOM, DefaultDockLayout.zoneOf("window.shell"))
    }

    @Test
    fun DockLayout_Ratios_LeaveRoomForCentre() {
        assertTrue(DefaultDockLayout.LEFT_RATIO + DefaultDockLayout.RIGHT_RATIO < 0.6f)
        assertTrue(DefaultDockLayout.BOTTOM_RATIO < 0.5f)
    }
}
