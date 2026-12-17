package com.pafoid.skate.editor.automation

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class UiProbeTest {
    private var reads = 0

    @BeforeEach
    fun setUp() {
        UiProbe.active = false
        UiProbe.rect = UiProbe.ItemRect {
            reads++
            UiItem(emptyList(), UiNode.of(null), 1f, 2f, 3f, 4f)
        }
    }

    @AfterEach
    fun tearDown() {
        UiProbe.active = false
        UiProbe.rect = UiProbe.ItemRect.IMGUI
    }

    @Test
    fun Inactive_RecordsNothingAndNeverReadsImGui() {
        UiProbe.scope("window.a") {
            UiProbe.item("btn.ok")
            UiProbe.row("lbl.x", "X")
            UiProbe.rowControl()
            UiProbe.popupItem("30 FPS")
        }
        UiProbe.endFrame()
        assertEquals(0, reads)
        assertTrue(UiProbe.lastFrame.isEmpty())
        assertFalse(UiProbe.active)
    }

    @Test
    fun Active_RecordsItemsUnderTheirScopes_ShownAfterTheFrameEnds() {
        UiProbe.active = true
        UiProbe.scope("window.a", "A") {
            UiProbe.scope("cat.game", "Game") { UiProbe.item("btn.ok", "OK") }
            UiProbe.item("btn.cancel")
        }
        assertTrue(UiProbe.lastFrame.isEmpty(), "the frame still draws")
        UiProbe.endFrame()
        assertEquals(listOf("window.a/cat.game/btn.ok", "window.a/btn.cancel"), UiProbe.lastFrame.map { it.describe() })
        assertEquals(1f, UiProbe.lastFrame[0].minX)
        UiProbe.endFrame()
        assertTrue(UiProbe.lastFrame.isEmpty(), "each frame starts empty")
    }

    @Test
    fun Row_ReportsItsControlOnce_WithItsValue() {
        UiProbe.active = true
        UiProbe.scope("window.a") {
            UiProbe.row("lbl.fps", "Target FPS")
            UiProbe.rowValue("30 FPS")
            UiProbe.rowControl()
            UiProbe.rowControl() // row() itself after propertyRow's widget: already reported
        }
        UiProbe.endFrame()
        val item = UiProbe.lastFrame.single()
        assertEquals("window.a/lbl.fps", item.describe())
        assertEquals("30 FPS", item.value)
    }

    @Test
    fun PopupItem_IsUnderPopupWhateverTheScope() {
        UiProbe.active = true
        UiProbe.scope("window.a") { UiProbe.popupItem("30 FPS") }
        UiProbe.endFrame()
        assertTrue(UiPath.parse("popup/30 FPS").matches(UiProbe.lastFrame.single()))
    }
}
