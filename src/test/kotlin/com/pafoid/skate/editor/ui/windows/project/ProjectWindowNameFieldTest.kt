package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.scripting.code.CodeFileKind
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.actions.CodeControls
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ProjectControls
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiKey
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ProjectWindowNameFieldTest {
    @TempDir
    lateinit var dir: File

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    private val calls = ArrayList<String>()
    private lateinit var window: ProjectWindow

    @BeforeEach
    fun open() {
        repeat(60) { File(dir, "file%02d.txt".format(it)).writeText("") }
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns StringManager(mockk(relaxed = true), "en")
            every { eventSystem } returns EventSystem()
        }
        val projects = mockk<ProjectManager>(relaxed = true) {
            every { hasProject() } returns true
            every { getProjectDirectory() } returns dir
        }
        window = ProjectWindow(engine, projects).also { it.isOpen.set(true) }
        EditorViews.project = object : ProjectControls {
            override fun createFile(path: String, isDirectory: Boolean, content: String?) {
                calls += "create ${File(path).name}"
            }

            override fun renameFile(path: String, newName: String) {
                calls += "rename ${File(path).name} to $newName"
            }
        }
        EditorViews.code = object : CodeControls {
            override fun newFile(directory: File, kind: CodeFileKind, input: String) {
                calls += "code $input"
            }
        }
        UiProbe.active = true
        frames()
    }

    @AfterEach
    fun reset() {
        UiProbe.active = false
        EditorViews.reset()
    }

    private fun frames(count: Int = 3) = repeat(count) {
        ImGuiTestHarness.frame {
            ImGui.setNextWindowSize(400f, 400f)
            window.imgui()
        }
        UiProbe.endFrame()
    }

    private fun item(name: String) = UiProbe.lastFrame.last { name in it.node.keys || it.node.text == name }

    private fun click(name: String, button: Int = 0) {
        val io = ImGui.getIO()
        val target = item(name)
        io.addMousePosEvent(target.centerX, target.centerY)
        frames(2)
        io.addMouseButtonEvent(button, true)
        frames(1)
        io.addMouseButtonEvent(button, false)
        frames()
    }

    private fun type(text: String) {
        text.forEach { ImGui.getIO().addInputCharacter(it.code) }
        frames()
    }

    private fun press(key: Int) {
        ImGui.getIO().addKeyEvent(key, true)
        frames(1)
        ImGui.getIO().addKeyEvent(key, false)
        frames()
    }

    private fun isFieldShown() = UiProbe.lastFrame.any { "project.inline_name" in it.node.keys }

    @Test
    fun rename_IsReadyForTyping_AndRenamesOnEnterOnly() {
        click("file01.txt", button = 1)
        click("context.project.rename")
        assertTrue(item("project.inline_name").visible, "scrolled into view")
        type("notes.md")
        assertEquals("notes.md", item("project.inline_name").value)
        assertEquals(emptyList<String>(), calls)
        press(ImGuiKey.Enter)
        assertEquals(listOf("rename file01.txt to notes.md"), calls)
        assertEquals(false, isFieldShown())
    }

    @Test
    fun rename_IsCancelledByEscape() {
        click("file01.txt", button = 1)
        click("context.project.rename")
        type("notes.md")
        press(ImGuiKey.Escape)
        assertEquals(false, isFieldShown())
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun newFile_IsCreatedOnEnterOnly() {
        File(dir, "Aaa").mkdirs()
        click("context.browser.refresh.tooltip")
        click("Aaa", button = 1)
        click("context.project.new_file")
        type("Main.md")
        assertEquals(emptyList<String>(), calls)
        press(ImGuiKey.Enter)
        assertEquals(listOf("create Main.md"), calls)
    }
}
