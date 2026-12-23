package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ProjectWindowRefreshTest {
    @TempDir
    lateinit var dir: File

    private val events = EventSystem()

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @AfterEach
    fun reset() {
        UiProbe.active = false
        EditorViews.reset()
    }

    private fun shownNames(window: ProjectWindow): List<String> {
        repeat(2) {
            ImGuiTestHarness.frame {
                ImGui.setNextWindowSize(400f, 400f)
                window.imgui()
            }
            UiProbe.endFrame()
        }
        return UiProbe.lastFrame.map { it.node.text }
    }

    @Test
    fun ProjectWindow_ShowsImportedFolderWhenFilesChange() {
        File(dir, "Assets").mkdirs()
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns StringManager(mockk(relaxed = true), "en")
            every { eventSystem } returns events
        }
        val projects = mockk<ProjectManager>(relaxed = true) {
            every { hasProject() } returns true
            every { getProjectDirectory() } returns dir
        }
        val window = ProjectWindow(engine, projects).also { it.isOpen.set(true) }
        UiProbe.active = true
        assertTrue("Assets" in shownNames(window))

        val imported = File(dir, "Imported").apply { mkdirs() }
        assertFalse("Imported" in shownNames(window))
        events.publish(FileSystemEvent.FileSystemChangedEvent(imported.path))
        assertTrue("Imported" in shownNames(window))
    }
}
