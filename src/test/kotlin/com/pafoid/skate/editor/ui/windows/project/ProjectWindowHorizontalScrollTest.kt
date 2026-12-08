package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.systems.ProjectManager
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
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * EDT-129: the Project window's tree scrolls sideways at a narrow dock, so a file deep in nested folders can be
 * reached; revealing it (Search Anywhere, EDT-61) scrolls to its name. Real window, headless ImGui frames.
 */
class ProjectWindowHorizontalScrollTest {
    @TempDir
    lateinit var dir: File

    private val events = EventSystem()
    private lateinit var window: ProjectWindow
    private lateinit var deep: File

    @BeforeEach
    fun setup() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1600f, 1000f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        ImGuiStyleManager.sync("dark")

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
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    private fun frames(n: Int = 3, width: Float = 220f) = repeat(n) {
        ImGui.newFrame()
        ImGui.setNextWindowPos(20f, 20f)
        ImGui.setNextWindowSize(width, 400f)
        window.imgui()
        ImGui.render()
    }

    @Test
    fun DeepFile_CanBeReachedByHorizontalScroll_AndRevealScrollsToIt() {
        assertEquals(0f, window.treeScrollXLastFrame.second, "closed folders fit")

        events.publish(FileSystemEvent.RevealInProject(deep.path))
        frames(4)
        val (scroll, max) = window.treeScrollXLastFrame
        assertTrue(max > 0f, "the open deep tree is wider than the dock: it scrolls sideways")
        assertTrue(scroll > 0f && scroll <= max, "revealing the file scrolled to its name: $scroll of $max")

        frames(3, width = 1400f)
        assertEquals(0f, window.treeScrollXLastFrame.second, "a wide dock needs no sideways scroll")
    }
}
