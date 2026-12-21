package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.keyStrings
import imgui.ImGui
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The shared empty-state card of complex components: keys, layout, buttons, docs link, Advanced fold. */
class SetupCardTest {
    private val asserts = mutableListOf<String>()
    private val requested = mutableSetOf<String>()
    private val strings = keyStrings(requested)
    private val defaultOpenHelp = SetupCard.openHelp

    @AfterEach
    fun teardown() {
        SetupCard.openHelp = defaultOpenHelp
        SetupCard.expandAll = false
    }

    @Test
    fun ACardsKeys_HangOffItsPrefix() {
        assertEquals(
            SetupCard.Keys("ik.setup.card.title", "ik.setup.card.what", "ik.setup.card.hint"),
            SetupCard.Keys("ik.setup.card"),
        )
    }

    @Test
    fun AButton_WrapsOnlyWhenItWouldPassTheRightEdge() {
        assertFalse(SetupCard.wraps(x = 100f, width = 80f, right = 200f))
        assertFalse(SetupCard.wraps(x = 100f, width = 100f, right = 200f), "a button that just fits stays on the line")
        assertTrue(SetupCard.wraps(x = 150f, width = 80f, right = 200f))
    }

    @Test
    fun TheCard_DrawsTitleWhatHintChoicesExtraAndDocs_WithBalancedStacks() {
        var extra = 0
        val choices = listOf(SetupCard.Choice("a.choice") {}, SetupCard.Choice("b.choice", enabled = false) {})
        for (width in listOf(460f, 160f)) {
            ImGuiTestHarness.use(themes = false, asserts = asserts) {
                repeat(2) {
                    ImGuiTestHarness.windowFrame("Properties##card", 0f, 0f, width, 600f) {
                        SetupCard.draw(strings, "demo.card", "demo_topic", choices) { extra++ }
                    }
                }
            }
        }
        assertTrue(asserts.isEmpty(), "$asserts")
        assertEquals(4, extra, "the extra row is drawn once a frame")
        val expected = listOf(
            "demo.card.title", "demo.card.what", "demo.card.hint", "a.choice", "b.choice",
            SetupCard.DOCS_KEY,
        )
        assertEquals(emptyList<String>(), expected.filter { it !in requested })
    }

    @Test
    fun ACardWithoutHelpTopic_HasNoDocsLink() {
        ImGuiTestHarness.use(themes = false, asserts = asserts) {
            ImGuiTestHarness.windowFrame("Properties##card", 0f, 0f, 400f, 400f) {
                SetupCard.draw(strings, "demo.card", null, emptyList())
            }
        }
        assertFalse(SetupCard.DOCS_KEY in requested)
    }

    @Test
    fun ClickingAChoice_RunsIt_AndADisabledOneDoesNot() {
        var runs = 0
        clickLastItem { SetupCard.choiceRow(strings, listOf(SetupCard.Choice("a.choice") { runs++ })) }
        assertEquals(1, runs, "one click, one run")
        runs = 0
        clickLastItem { SetupCard.choiceRow(strings, listOf(SetupCard.Choice("a.choice", enabled = false) { runs++ })) }
        assertEquals(0, runs, "a disabled choice does nothing")
    }

    @Test
    fun ClickingTheDocsLink_OpensTheTopicInHelp() {
        val opened = mutableListOf<String>()
        SetupCard.openHelp = { opened += it }
        clickLastItem { SetupCard.docsLink(strings, "ik_setup") }
        assertEquals(listOf("ik_setup"), opened)
    }

    @Test
    fun Advanced_IsFoldedByDefault_AndOpensForTests() {
        var drawn = 0
        ImGuiTestHarness.use(themes = false, asserts = asserts) {
            ImGuiTestHarness.windowFrame("Properties##adv", 0f, 0f, 400f, 400f) {
                SetupCard.advanced(strings, "demo") { drawn++ }
            }
            assertEquals(0, drawn, "folded: the raw fields stay out of the way")
            ImGuiTestHarness.windowFrame("Properties##adv2", 0f, 0f, 400f, 400f) {
                SetupCard.advanced(strings, "demo", forceOpen = true) { drawn++ }
            }
        }
        assertTrue(asserts.isEmpty(), "$asserts")
        assertEquals(1, drawn)
        assertTrue(SetupCard.ADVANCED_KEY in requested)
    }

    /** Draws [body] for a few frames and clicks the centre of its last item. */
    private fun clickLastItem(body: () -> Unit) {
        var rect = floatArrayOf(0f, 0f, 0f, 0f)
        ImGuiTestHarness.use(themes = false, asserts = asserts) {
            fun frame() = ImGuiTestHarness.windowFrame("Properties##click", 0f, 0f, 400f, 300f) {
                body()
                rect = floatArrayOf(
                    ImGui.getItemRectMinX(), ImGui.getItemRectMinY(), ImGui.getItemRectMaxX(), ImGui.getItemRectMaxY(),
                )
            }
            repeat(2) { frame() }
            val io = ImGui.getIO()
            io.addMousePosEvent((rect[0] + rect[2]) / 2f, (rect[1] + rect[3]) / 2f)
            frame()
            io.addMouseButtonEvent(0, true)
            frame()
            io.addMouseButtonEvent(0, false)
            frame()
        }
        assertTrue(asserts.isEmpty(), "$asserts")
    }
}
