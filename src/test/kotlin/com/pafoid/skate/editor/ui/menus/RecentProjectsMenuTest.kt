package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class RecentProjectsMenuTest {
    @TempDir
    lateinit var dir: File

    private val serializer = Serializer()
    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }

    private fun project(name: String, lastOpened: Long = 1_000L): File {
        val folder = File(dir, name).apply { mkdirs() }
        val file = File(folder, "$name.skateproject")
        val project = Project(name = name, projectPath = file.path, defaultScene = "MainScene", scenesPath = emptyList(), lastOpenedDate = lastOpened)
        file.writeText(serializer.encode(project))
        return file
    }

    private val read: (File) -> Project? = { ProjectFileReader.readOrNull(serializer, it) }

    @Test
    fun Entries_ListRecentProjectsNewestFirst_WithTheCurrentTicked_AndMissingOnesGreyed() {
        val park = project("Park", lastOpened = 5_000L)
        val city = project("City")
        val gone = File(dir, "Gone/Gone.skateproject")
        val broken = File(dir, "Broken.skateproject").apply { writeText("{ not json") }
        val entries = RecentProjectsMenu.entries(listOf(park.path, city.path, gone.path, broken.path, park.path), currentPath = city.path, read = read)

        assertEquals(listOf("Park", "City", "Broken"), entries.map { it.name }, "newest first, duplicates and missing ones dropped, an unreadable one keeps its file name")
        assertEquals(listOf(true, true, false), entries.map { it.exists })
        assertEquals(listOf(false, true, false), entries.map { it.current })
        assertEquals(listOf(true, false, false), entries.map { it.opens }, "only another readable project opens")
        assertEquals(5_000L, entries[0].lastOpened)
    }

    @Test
    fun Picking_OpensTheProject_ButNotTheOpenOneOrAnUnreadableOne() {
        val events = EventSystem()
        val opened = mutableListOf<String>()
        val hidden = mutableListOf<String>()
        events.subscribe<ProjectEvent.OpenProjectRequested> { opened += it.projectPath }
        events.subscribe<WindowAction.Hide> { hidden += it.name }
        val park = project("Park")
        val city = project("City")
        val menu = RecentProjectsMenu(strings, events, { listOf(park.path, city.path, File(dir, "x.skateproject").apply { writeText("{ not json") }.path) }, { city.path }, read)
        val entries = RecentProjectsMenu.entries(listOf(park.path, city.path, File(dir, "x.skateproject").apply { writeText("{ not json") }.path), city.path, read)

        assertTrue(menu.pick(entries[0]))
        assertFalse(menu.pick(entries[1]), "the open project")
        assertFalse(menu.pick(entries[2]), "unreadable")
        assertEquals(listOf(park.absoluteFile.path), opened)
        assertEquals(listOf("window.project_wizard"), hidden)
    }

    @Test
    fun LongFolders_AreShortenedInTheMiddle() {
        val long = "C:\\Users\\someone\\Documents\\Games\\Skate\\Projects\\Downtown Park Remake\\Final.skateproject"
        val short = RecentProjectsMenu.shortPath(long, max = 30)
        assertEquals(30, short.length)
        assertTrue(short.startsWith("C:\\Users") && short.endsWith("Park Remake") && "..." in short, short)
        assertEquals("C:\\Games\\Park", RecentProjectsMenu.shortPath("C:\\Games\\Park\\Park.skateproject").replace('/', '\\'))
    }

    @Test
    fun TheMenu_DrawsInAPopup_InEnglishAndFrench() {
        ImGui.createContext()
        try {
            val io = ImGui.getIO()
            io.iniFilename = null
            io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
            io.setDisplaySize(1200f, 800f)
            io.deltaTime = 1f / 60f
            ImGuiStyleManager.invalidate()
            ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
            ImGuiStyleManager.sync("dark")
            val park = project("Park")
            val menu = RecentProjectsMenu(strings, EventSystem(), { listOf(park.path, File(dir, "x.skateproject").apply { writeText("{ not json") }.path) }, { null }, read)
            for (locale in listOf("en", "fr")) {
                strings.setLocale(locale)
                var drawn = false
                repeat(3) {
                    ImGui.newFrame()
                    ImGui.begin("Bar")
                    if (it == 0) {
                        menu.refresh()
                        ImGui.openPopup(RecentProjectsMenu.POPUP)
                    }
                    if (ImGui.beginPopup(RecentProjectsMenu.POPUP)) {
                        menu.render()
                        drawn = true
                        ImGui.endPopup()
                    }
                    ImGui.end()
                    ImGui.render()
                }
                assertTrue(drawn, locale)
            }
        } finally {
            ImGuiStyleManager.library = ThemeLibrary(emptyList())
            ImGui.destroyContext()
        }
    }

    @Test
    fun StringsExistInEnglishAndFrench() {
        val keys = listOf(
            "lbl.recent_projects.title", "lbl.recent_projects.not_found", "lbl.recent_projects.current", "lbl.recent_projects.tooltip",
            "tooltip.switch_projects", "lbl.no_recent_projects", "menu.file.open_project_menu", "menu.file.new_project",
        )
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            keys.forEach { assertFalse(strings.getString(it).startsWith("!!"), "$locale $it") }
        }
        strings.setLocale("en")
        assertEquals("C:/p/Park.skateproject\nLast opened: Just now", strings.getString("lbl.recent_projects.tooltip", "C:/p/Park.skateproject", "Just now"))
    }
}
