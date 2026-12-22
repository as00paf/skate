package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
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

class ProjectWindowHorizontalScrollTest {
    @TempDir
    lateinit var dir: File

    private val events = EventSystem()
    private lateinit var window: ProjectWindow
    private lateinit var deep: File

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @BeforeEach
    fun setup() {
        val folders = File(dir, "Assets/Levels/Downtown/Plaza/Props/Benches/Wooden/Variants")
        folders.mkdirs()
        deep = File(folders, "bench_wooden_weathered_long_name.prefab.json").apply { writeText("{}") }
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns strings
            every { eventSystem } returns events
        }
        val projects = mockk<ProjectManager>(relaxed = true) {
            every { hasProject() } returns true
            every { getProjectDirectory() } returns dir
        }
        window = ProjectWindow(engine, projects).also { it.isOpen.set(true) }
        frames()
    }

    @AfterEach
    fun resetViews() = EditorViews.reset()

    private fun frames(n: Int = 3, width: Float = 220f) = repeat(n) {
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(20f, 20f)
            ImGui.setNextWindowSize(width, 400f)
            window.imgui()
        }
    }

    @Test
    fun DeepFile_CanBeReachedByHorizontalScroll_AndRevealScrollsToIt() {
        assertEquals(0f, window.treeScrollXLastFrame.second, "closed folders fit")

        EditorViews.projectFiles.reveal(deep.path)
        frames(4)
        val (scroll, max) = window.treeScrollXLastFrame
        assertTrue(max > 0f, "the open deep tree is wider than the dock: it scrolls sideways")
        assertTrue(scroll > 0f && scroll <= max, "revealing the file scrolled to its name: $scroll of $max")

        frames(3, width = 1400f)
        assertEquals(0f, window.treeScrollXLastFrame.second, "a wide dock needs no sideways scroll")
    }
}
