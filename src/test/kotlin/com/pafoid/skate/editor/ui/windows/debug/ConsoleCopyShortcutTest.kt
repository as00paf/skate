package com.pafoid.skate.editor.ui.windows.debug

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.testing.orFail
import imgui.ImGui
import imgui.callback.ImStrConsumer
import imgui.callback.ImStrSupplier
import imgui.flag.ImGuiKey
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class ConsoleCopyShortcutTest {
    @JvmField
    @RegisterExtension
    val imgui = ImGuiTestHarness.PerTest()

    private val logger = LoggerService()
    private lateinit var console: ConsoleWindow
    private var clipboard = "old text"
    private val requested = mutableListOf<String>()

    @BeforeEach
    fun setup() {
        val engine = mockk<Engine>(relaxed = true)
        every { engine.stringManager } returns keyStrings(requested)
        every { engine.eventSystem } returns EventSystem()
        every { engine.logger } returns logger
        console = ConsoleWindow(engine)
        ImGui.getIO().setSetClipboardTextFn(object : ImStrConsumer() {
            override fun accept(text: String) {
                clipboard = text
            }
        })
        ImGui.getIO().setGetClipboardTextFn(object : ImStrSupplier() {
            override fun get(): String = clipboard
        })
        listOf("first", "second", "third").forEach { logger.log(it, source = "engine") }
        UiProbe.active = true
        repeat(3) { frame() }
    }

    @AfterEach
    fun teardown() {
        UiProbe.active = false
    }

    private fun frame() {
        ImGuiTestHarness.frame {
            ImGui.setNextWindowSize(900f, 600f)
            console.imgui()
        }
        UiProbe.endFrame()
    }

    private fun click(key: String) {
        val item = UiProbe.lastFrame.first { it.node.matchesKey(key) }
        val io = ImGui.getIO()
        io.addMousePosEvent(item.centerX, item.centerY)
        frame()
        io.addMouseButtonEvent(0, true)
        frame()
        io.addMouseButtonEvent(0, false)
        frame()
    }

    private fun hold(key: Int, body: () -> Unit) {
        ImGui.getIO().addKeyEvent(key, true)
        frame()
        body()
        ImGui.getIO().addKeyEvent(key, false)
        frame()
    }

    private fun copy() = hold(ImGuiKey.ModCtrl) { hold(ImGuiKey.C) {} }

    private fun copiedMessages() = ImGui.getClipboardText().orFail().trim().lines().map { it.substringAfter("] ") }

    @Test
    fun AClickedRow_IsCopiedByCtrlC() {
        click("row.1")
        copy()
        assertEquals(listOf("second"), copiedMessages())
    }

    @Test
    fun SeveralSelectedRows_AreCopiedByCtrlC_InTheOrderShown() {
        click("row.2")
        hold(ImGuiKey.ModCtrl) { click("row.0") }
        copy()
        assertEquals(listOf("first", "third"), copiedMessages())
    }

    @Test
    fun CtrlCInTheSearchField_LeavesTheRowsAlone() {
        click("row.1")
        click("lbl.search")
        copy()
        assertFalse("second" in clipboard)
    }

    @Test
    fun ALevelWithoutMessages_NamesTheFilter_NotTheSearch() {
        click("btn.console.filter.warn")
        frame()
        assertTrue("lbl.console.no_level.hint" in requested)
        assertFalse("empty.search.hint" in requested)
    }
}
