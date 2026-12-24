package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.DefaultDockLayout.Zone
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImString
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class WindowFocusTest {
    private val strings: StringManager = mockk(relaxed = true)

    private class Probe(name: String, private val strings: StringManager) : EditorWindow(name) {
        val text = ImString(64)
        var visible = false
        var focused = false
        var typeHere = false

        override fun imgui() {
            visible = beginWindow(strings)
            focused = ImGui.isWindowFocused()
            if (visible) {
                if (typeHere) ImGui.setKeyboardFocusHere()
                typeHere = false
                ImGui.inputText("##text", text)
            }
            ImGui.end()
        }
    }

    private val zones = linkedMapOf(
        "window.hierarchy" to Zone.LEFT,
        "window.console" to Zone.BOTTOM,
        "window.profiler" to Zone.BOTTOM,
        "window.script_editor" to Zone.BOTTOM,
        "window.shell" to Zone.BOTTOM,
    )
    private val probes = zones.keys.associateWith { Probe(it, strings) }
    private val registry = mockk<WindowRegistry> { every { getWindow(any()) } answers { probes[firstArg()] } }
    private val manager = WindowManager(strings, registry, mockk(relaxed = true))
    private val dock = HeadlessDock(zones.mapKeys { (name, _) -> probes.getValue(name).title(strings) })

    @BeforeEach
    fun setup() {
        dock.create()
        probes.values.forEach { it.isOpen.set(true) }
        frames()
    }

    @AfterEach
    fun teardown() {
        ToolWindowStates.reset()
        MaximizeSession.reset()
        dock.destroy()
    }

    private fun frames(count: Int = 4) = repeat(count) {
        dock.frame(windows = { probes.values.filter { it.isOpen.get() }.forEach { it.imgui() } })
    }

    private fun probe(name: String) = probes.getValue("window.$name")

    private fun frontTabs() = probes.values.filter { it.isOpen.get() && it.visible }.map { it.name }.toSet()

    private fun show(name: String) {
        manager.show("window.$name")
        frames()
    }

    private fun typeInto(name: String) {
        show(name)
        probe(name).typeHere = true
        frames()
        ImGui.getIO().addInputCharactersUTF8("a")
        frames()
        assertEquals("a", probe(name).text.get())
    }

    @Test
    fun Show_BringsAWindowToTheFrontWithTheFocus_OpenBehindATabOrClosed() {
        show("console")
        show("profiler")
        assertFalse(probe("console").visible)

        show("console")
        assertTrue(probe("console").visible && probe("console").focused, "it was open behind the Profiler")

        probe("shell").isOpen.set(false)
        frames()
        show("shell")
        assertTrue(probe("shell").visible && probe("shell").focused, "it was closed")
    }

    @Test
    fun AWindowOpenedForAnOperation_LeavesTheTypingWhereItIs() {
        probe("shell").isOpen.set(false)
        for (name in listOf("hierarchy", "console")) {
            typeInto(name)

            manager.keepFocus { manager.show("window.shell") }
            frames()
            ImGui.getIO().addInputCharactersUTF8("b")
            frames()

            assertTrue(probe("shell").isOpen.get())
            assertEquals("ab", probe(name).text.get(), "typing in $name")
            probe("shell").isOpen.set(false)
            frames()
        }
    }

    @Test
    fun WindowsRestoredAtStartUp_KeepTheSavedFrontTab() {
        show("profiler")
        val front = frontTabs()
        val saved = ImGui.saveIniSettingsToMemory()

        probes.values.forEach { it.isOpen.set(false) }
        frames()
        ImGui.loadIniSettingsFromMemory(saved)
        frames()
        probes.values.forEach { it.isOpen.set(true) }
        frames()

        assertEquals(setOf("window.hierarchy", "window.profiler"), front)
        assertEquals(front, frontTabs())
        assertTrue(probes.values.none { it.focused })
    }
}
