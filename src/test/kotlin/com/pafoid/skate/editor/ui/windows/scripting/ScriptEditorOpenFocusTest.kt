package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.imgui.DefaultDockLayout.Zone
import com.pafoid.skate.editor.imgui.HeadlessDock
import com.pafoid.skate.editor.imgui.WindowManager
import com.pafoid.skate.editor.imgui.WindowRegistry
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.scripting.ScriptTabs
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.WindowControls
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import imgui.ImGui
import imgui.flag.ImGuiKey
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ScriptEditorOpenFocusTest {
    @TempDir
    lateinit var dir: File

    private val strings = keyStrings(mutableListOf())
    private val engine = mockk<Engine>(relaxed = true) {
        every { eventSystem } returns EventSystem()
        every { stringManager } returns strings
    }
    private val tabs = ScriptTabs()
    private val window = ScriptEditorWindow(engine, mockk(relaxed = true), mockk(relaxed = true), tabs)
    private val registry = mockk<WindowRegistry> { every { getWindow(any()) } returns window }
    private val manager = WindowManager(strings, registry, mockk(relaxed = true))
    private val dock = HeadlessDock(
        linkedMapOf("Files" to Zone.LEFT, window.title(strings) to Zone.BOTTOM, "Console" to Zone.BOTTOM),
    )

    @AfterEach
    fun teardown() {
        EditorViews.reset()
        dock.destroy()
    }

    private fun frame(file: File) = dock.frame(windows = {
        ImGui.begin("Files")
        ImGui.selectable(file.name)
        if (ImGui.isItemHovered() && ImGui.isMouseDoubleClicked(0)) window.controls.open(file)
        val x = ImGui.getItemRectMinX() + 4f
        val y = ImGui.getItemRectMinY() + 4f
        ImGui.end()
        if (consoleFirst) ImGui.setNextWindowFocus()
        consoleFirst = false
        ImGui.begin("Console")
        ImGui.end()
        window.imgui()
        row = x to y
    })

    private var row = 0f to 0f
    private var consoleFirst = false

    private fun doubleClick(file: File) {
        val io = ImGui.getIO()
        io.addMousePosEvent(row.first, row.second)
        frame(file)
        for (down in listOf(true, false, true, false)) {
            io.addMouseButtonEvent(0, down)
            frame(file)
        }
        repeat(6) { frame(file) }
    }

    private fun start(text: String): File {
        val file = File(dir, "a.lua").apply { writeText(text) }
        dock.create()
        window.isOpen.set(true)
        EditorViews.windows = object : WindowControls by WindowControls.None {
            override fun show(name: String) = manager.show(name)
        }
        repeat(4) { frame(file) }
        return file
    }

    private fun press(file: File, vararg keys: Int) {
        for (down in listOf(true, false)) {
            keys.forEach { ImGui.getIO().addKeyEvent(it, down) }
            repeat(4) { frame(file) }
        }
    }

    private fun type(file: File, text: String) {
        ImGui.getIO().addInputCharactersUTF8(text)
        repeat(3) { frame(file) }
    }

    @Test
    fun GoToLine_PutsTheTypingOnThatLine() {
        val file = start("a\nb")
        doubleClick(file)

        press(file, ImGuiKey.ModCtrl, ImGuiKey.G)
        type(file, "2")
        press(file, ImGuiKey.Enter)
        type(file, "y")

        assertEquals("a\nyb", tabs.find(file)?.text)
    }

    @Test
    fun AFileChangedByAnotherProgram_IsShown_WhileTheTabIsBeingTypedIn() {
        val file = start("old")
        doubleClick(file)

        file.writeText("theirs, longer")
        repeat(60) { frame(file) }
        assertEquals("theirs, longer" to false, tabs.find(file)?.let { it.text to it.isDirty })

        type(file, "x")
        assertEquals("xtheirs, longer", tabs.find(file)?.text, "typing goes on where the caret was")
    }

    @Test
    fun ADoubleClickedFile_IsTypedIntoAtOnce_AlsoFromBehindAnotherTab() {
        val file = start("")

        for (expected in listOf("x", "xx")) {
            consoleFirst = true
            repeat(30) { frame(file) }
            doubleClick(file)
            type(file, "x")
            assertEquals(expected, tabs.find(file)?.text)
        }
    }
}
