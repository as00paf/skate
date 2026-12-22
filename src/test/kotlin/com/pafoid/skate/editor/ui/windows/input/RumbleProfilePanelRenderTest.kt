package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.RumbleManager
import com.pafoid.skate.engine.input.RumbleProfile
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class RumbleProfilePanelRenderTest {
    @AfterEach
    fun resetEditorViews() = EditorViews.reset()

    private val mappings = InputMappings()
    private var hasProject = true
    private val commands = ArrayList<Command>()
    private val projects = mockk<ProjectManager>(relaxed = true)
    private lateinit var panel: InputTestPanel

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @BeforeEach
    fun setup() {
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg() }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg() }
        every { projects.currentProject?.gameplaySettings?.inputMappings } answers { mappings.takeIf { hasProject } }
        every { projects.hasProject() } answers { hasProject }
        val undo = mockk<UndoRedoManager>(relaxed = true)
        val command = slot<Command>()
        every { undo.executeCommand(capture(command)) } answers { commands += command.captured; command.captured.execute() }
        EditorViews.session = EditorSession(mockk(relaxed = true), projects, undo)
        val rumble = RumbleManager()
        panel = InputTestPanel(
            strings, mockk<InputProvider>(relaxed = true), { null }, { null }, { rumble },
            { mappings.rumbleProfiles.takeIf { hasProject } },
        )
        frames()
    }

    private fun frames(n: Int = 2) = repeat(n) {
        ImGuiTestHarness.windowFrame("Key Bindings", 20f, 20f, width = 600f, height = 700f) {
            panel.renderRumble(emptyList())
        }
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
