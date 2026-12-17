package com.pafoid.skate.editor.automation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class UiPathTest {
    private fun node(key: String?, text: String = key.orEmpty()) = UiNode.of(key, text)
    private fun item(vararg scope: UiNode, node: UiNode, x: Float = 0f) =
        UiItem(scope.toList(), node, x, 0f, x + 10f, 10f)

    private val window = node("window.project_settings", "Project Settings")
    private val game = node("settings.project.game", "Game")
    private val fps = item(window, game, node = node("lbl.export.target_fps", "Target FPS"))

    @Test
    fun Matches_ByKeyOrShownText_SkippingUnnamedScopes() {
        assertTrue(UiPath.parse("window.project_settings/lbl.export.target_fps").matches(fps))
        assertTrue(UiPath.parse("window.project_settings/settings.project.game/lbl.export.target_fps").matches(fps))
        assertTrue(UiPath.parse("Project Settings/Game/Target FPS").matches(fps))
    }

    @Test
    fun DoesNotMatch_OtherRootLastSegmentOrScopeOrder() {
        assertFalse(UiPath.parse("window.editor_settings/lbl.export.target_fps").matches(fps))
        assertFalse(UiPath.parse("window.project_settings/settings.project.game").matches(fps))
        assertFalse(UiPath.parse("window.project_settings/settings.project.physics/lbl.export.target_fps").matches(fps))
        assertFalse(UiPath.parse("lbl.export.target_fps").matches(fps), "a one-segment path names a top-level item")
    }

    @Test
    fun OneSegment_MatchesTopLevelItem() {
        val menuButton = item(node = node(UiPath.MENU, "Main menu"))
        assertTrue(UiPath.parse("menu").matches(menuButton))
        assertFalse(UiPath.parse("menu").matches(item(node(UiPath.MENU), node = node("menu.settings"))))
    }

    @Test
    fun Find_KeyMatchesWinOverTextMatches() {
        val byKey = item(window, node = node("btn.ok", "Apply"))
        val byText = item(window, node = node("btn.apply", "btn.ok"), x = 50f)
        assertEquals(listOf(byKey), UiPath.parse("window.project_settings/btn.ok").find(listOf(byText, byKey)))
    }

    @Test
    fun Find_ReturnsEveryMatchSoCallersCanReportAmbiguity() {
        val a = item(window, node = node(null, "Reset"))
        val b = item(window, node = node(null, "Reset"), x = 40f)
        assertEquals(2, UiPath.parse("window.project_settings/Reset").find(listOf(a, b)).size)
    }

    @Test
    fun PlainText_DropsImGuiIdAndLeadingIcons() {
        assertEquals("Project Settings", UiNode.plain("\uF1DE Project Settings##project_settings"))
        assertEquals("30 FPS", UiNode.plain("30 FPS"))
    }

    @Test
    fun Parse_RejectsEmptySegments() {
        assertThrows<IllegalArgumentException> { UiPath.parse("menu//x") }
        assertEquals("menu/menu.settings", UiPath.parse("menu/menu.settings/project_settings").parent().toString())
        assertEquals(null, UiPath.parse("menu").parent())
    }

    @Test
    fun Shows_ChecksValueThenText() {
        val combo = fps.copy(value = "30 FPS")
        assertTrue(combo.shows("30 FPS"))
        assertTrue(combo.shows("Target"))
        assertFalse(combo.shows("60 FPS"))
    }
}
