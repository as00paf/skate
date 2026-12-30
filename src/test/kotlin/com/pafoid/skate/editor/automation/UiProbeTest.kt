package com.pafoid.skate.editor.automation

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class UiProbeTest {
    private var reads = 0
    private val scroller = UiProbe.scroller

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
        UiProbe.scroller = scroller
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

    @Test
    fun RowPart_IsUnderItsRow_AndOutsideARowNothing() {
        UiProbe.active = true
        UiProbe.scope("window.properties") {
            UiProbe.scope("Transform", "Transform") {
                UiProbe.item("X", value = "1.000", inRow = true) // no row yet: nothing
                UiProbe.row("translation", "Translation")
                UiProbe.item("X", value = "1.500", inRow = true)
                UiProbe.item("Y", value = "2.000", inRow = true)
                UiProbe.rowControl()
            }
        }
        UiProbe.endFrame()
        val items = UiProbe.lastFrame
        val row = "window.properties/Transform/translation"
        assertEquals(listOf("$row/X", "$row/Y", row), items.map { it.describe() })
        val x = UiPath.parse("window.properties/Transform/Translation/X").find(items).single()
        assertEquals("1.500", x.value)
    }

    @Test
    fun NestedScopes_FindAnEntityByItsPath() {
        UiProbe.active = true
        UiProbe.scope("window.hierarchy") {
            UiProbe.item(null, "Player", value = "selected")
            UiProbe.scope(null, "Player") {
                UiProbe.item("tbl.hierarchy.visibility", value = "on")
                UiProbe.item(null, "Board")
            }
            UiProbe.item(null, "Board")
        }
        UiProbe.endFrame()
        val items = UiProbe.lastFrame
        assertEquals(2, UiPath.parse("window.hierarchy/Board").find(items).size, "a name alone matches every depth")
        val board = UiPath.parse("window.hierarchy/Player/Board").find(items).single()
        assertEquals(listOf("window.hierarchy", "Player"), board.scope.map { it.keys.firstOrNull() ?: it.text })
        assertEquals("selected", UiPath.parse("window.hierarchy/Player").find(items).single().value)
        assertEquals("on", UiPath.parse("window.hierarchy/Player/tbl.hierarchy.visibility").find(items).single().value)
    }

    @Test
    fun Number_IsFormattedLikeImGuiDragFields() {
        assertEquals("1.500", uiNumber(1.5f))
        assertEquals("-0.250", uiNumber(-0.25f))
    }

    @Test
    fun Reveal_ScrollsOnlyTheClippedItemItNames() {
        var scrolls = 0
        UiProbe.scroller = Runnable { scrolls++ }
        UiProbe.rect = UiProbe.ItemRect { UiItem(emptyList(), UiNode.of(null), 0f, 0f, 1f, 1f, visible = false) }
        UiProbe.active = true
        UiProbe.reveal = UiPath.parse("window.a/Car")
        UiProbe.scope("window.a") {
            UiProbe.item(null, "Car")
            UiProbe.item(null, "Bike")
        }
        assertEquals(1, scrolls)
    }

    @Test
    fun Modal_ReportsAMarkerUnderItsKey() {
        UiProbe.active = true
        UiProbe.modal("lbl.confirm")
        UiProbe.endFrame()
        val marker = UiProbe.lastFrame.single()
        assertEquals(UiNode.MODAL, marker.node.keys.single())
        assertEquals("lbl.confirm", marker.scope.single().keys.single())
    }
}
