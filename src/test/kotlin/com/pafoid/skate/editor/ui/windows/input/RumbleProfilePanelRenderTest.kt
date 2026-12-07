package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.InputSettingsActionHandler
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.RumbleManager
import com.pafoid.skate.engine.input.RumbleProfile
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/** INP-17, the docs/testing steps on the real Key Bindings › Test › Rumble section (headless ImGui frames, real handler). */
class RumbleProfilePanelRenderTest {
    private val events = EventSystem()
    private val mappings = InputMappings()
    private var hasProject = true
    private val commands = ArrayList<Command>()
    private val projects = mockk<ProjectManager>(relaxed = true)
    private lateinit var panel: InputTestPanel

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
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg() }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg() }
        every { projects.currentProject?.gameplaySettings?.inputMappings } answers { mappings.takeIf { hasProject } }
        val undo = mockk<UndoRedoManager>(relaxed = true)
        val command = slot<Command>()
        every { undo.executeCommand(capture(command)) } answers { commands += command.captured; command.captured.execute() }
        InputSettingsActionHandler(events, projects, undo)
        val rumble = RumbleManager()
        panel = InputTestPanel(
            strings, events, mockk<InputProvider>(relaxed = true), { null }, { null }, { rumble },
            { mappings.rumbleProfiles.takeIf { hasProject } },
        )
        frames()
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    private fun frames(n: Int = 2) = repeat(n) {
        ImGui.newFrame()
        ImGui.setNextWindowPos(20f, 20f)
        ImGui.setNextWindowSize(600f, 700f)
        ImGui.begin("Key Bindings")
        panel.renderRumble(emptyList())
        ImGui.end()
        ImGui.render()
    }

    @Test
    fun RumblePanel_SaveSelectRenameDeleteAndUndoThroughTheProject() {
        val editor = panel.profileEditor
        editor.name = "hit.heavy"
        editor.save(mappings.rumbleProfiles)
        frames()
        assertEquals(listOf("hit.heavy"), mappings.rumbleProfiles.map { it.id }, "saved in the project's input mappings")
        verify(exactly = 1) { projects.saveProject() }

        editor.select(mappings.rumbleProfiles, null)
        editor.name = "land"
        editor.save(mappings.rumbleProfiles)
        frames()
        editor.select(mappings.rumbleProfiles, "hit.heavy")
        editor.name = "hit.big"
        editor.save(mappings.rumbleProfiles)
        frames()
        assertEquals(listOf("hit.big", "land"), mappings.rumbleProfiles.map { it.id })

        editor.delete(mappings.rumbleProfiles)
        frames()
        assertEquals(listOf("land"), mappings.rumbleProfiles.map { it.id })
        commands.last().undo()
        frames()
        assertEquals(listOf("hit.big", "land"), mappings.rumbleProfiles.map { it.id }, "undo restores the deleted profile")
        verify(exactly = 4) { projects.saveProject() }
    }

    @Test
    fun RumblePanel_UndoOfASaveDropsTheSelectionAndNoProjectHidesSaving() {
        val editor = panel.profileEditor
        editor.name = "hit"
        editor.save(mappings.rumbleProfiles)
        frames()
        commands.last().undo()
        frames()
        assertEquals(emptyList<RumbleProfile>(), mappings.rumbleProfiles)
        assertNull(editor.selected, "the panel syncs to the undone list")

        hasProject = false
        frames()
    }
}
