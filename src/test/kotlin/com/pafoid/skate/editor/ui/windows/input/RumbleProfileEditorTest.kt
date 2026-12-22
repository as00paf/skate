package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.InputSettingsOps
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.RumblePattern
import com.pafoid.skate.engine.input.RumbleProfile
import com.pafoid.skate.engine.input.RumbleProfileProblem
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RumbleProfileEditorTest {
    @AfterEach
    fun resetEditorViews() = EditorViews.reset()

    private val published = mutableListOf<InputSettingsOps.Rumble>()
    private val settings = RumbleTestSettings()
    private val editor = RumbleProfileEditor(settings) { published += it }
    private val hit = RumbleProfile("hit", strong = 1f, weak = 0.2f, duration = 0.15f, pattern = RumblePattern.PULSE)
    private val land = RumbleProfile("land", strong = 0.6f, weak = 0.6f, duration = 0.4f)

    @Test
    fun RumbleProfileEditor_SelectLoadsTheProfileIntoTheTester() {
        editor.select(listOf(hit, land), "hit")
        assertEquals("hit", editor.selected)
        assertEquals("hit", editor.name)
        assertEquals(hit, settings.toProfile("hit"))
        assertFalse(editor.dirty(listOf(hit, land)), "nothing to save right after loading")
        editor.select(listOf(hit, land), null)
        assertNull(editor.selected)
        assertEquals(hit, settings.toProfile("hit"), "unsaved keeps the values")
    }

    @Test
    fun RumbleProfileEditor_SaveNewThenEditAndRename() {
        settings.strong = 0.3f
        editor.name = "bad id"
        assertEquals(RumbleProfileProblem.INVALID_ID, editor.problem(emptyList()))
        assertFalse(editor.save(emptyList()))
        editor.name = "crash"
        assertTrue(editor.save(listOf(hit)))
        val add = published.last()
        assertEquals("command.rumble_profiles.add", add.labelKey)
        assertEquals(listOf(hit, settings.toProfile("crash")), add.after)
        assertEquals(listOf(hit), add.before)
        assertEquals("crash", editor.selected)

        val saved = add.after
        settings.weak = 0.9f
        assertTrue(editor.save(saved))
        assertEquals("command.rumble_profiles.save", published.last().labelKey)
        assertEquals(0.9f, published.last().after[1].weak)

        editor.name = "crash.big"
        assertTrue(editor.save(published.last().after))
        assertEquals(listOf("hit", "crash.big"), published.last().after.map { it.id }, "rename in place")
    }

    @Test
    fun RumbleProfileEditor_DuplicateIdAndUnchangedAreRefused() {
        editor.select(listOf(hit, land), "hit")
        assertFalse(editor.save(listOf(hit, land)), "unchanged")
        editor.name = "land"
        assertEquals(RumbleProfileProblem.DUPLICATE_ID, editor.problem(listOf(hit, land)))
        assertFalse(editor.save(listOf(hit, land)))
        assertTrue(published.isEmpty())
    }

    @Test
    fun RumbleProfileEditor_DeleteAndSyncAfterUndo() {
        assertFalse(editor.delete(listOf(hit)), "nothing selected")
        editor.select(listOf(hit, land), "land")
        assertTrue(editor.delete(listOf(hit, land)))
        assertEquals(listOf(hit), published.last().after)
        assertEquals("command.rumble_profiles.delete", published.last().labelKey)
        assertNull(editor.selected)

        editor.select(listOf(hit), "hit")
        editor.sync(emptyList())
        assertNull(editor.selected, "a profile removed elsewhere (undo) drops the selection")
    }

    @Test
    fun RumbleProfileSave_RunsTheOperation_UndoablyAndSavesTheProject() {
        val mappings = InputMappings(rumbleProfiles = listOf(hit))
        val projects = mockk<ProjectManager>(relaxed = true)
        every { projects.currentProject?.gameplaySettings?.inputMappings } returns mappings
        every { projects.hasProject() } returns true
        val undo = mockk<UndoRedoManager>(relaxed = true)
        val command = slot<Command>()
        every { undo.executeCommand(capture(command)) } answers { command.captured.execute() }
        val session = EditorSession(mockk(relaxed = true), projects, undo)
        EditorViews.session = session

        val live = RumbleProfileEditor(RumbleTestSettings())
        live.name = "land"
        assertTrue(live.save(mappings.rumbleProfiles))

        assertEquals(listOf("hit", "land"), mappings.rumbleProfiles.map { it.id })
        verify(exactly = 1) { projects.saveProject() }
        command.captured.undo()
        assertEquals(listOf(hit), mappings.rumbleProfiles)

        val unchanged = InputSettingsOps.Rumble(listOf(hit), "command.rumble_profiles.save", listOf(hit))
        session.run(InputSettingsOps.setRumbleProfiles, unchanged)
        verify(exactly = 1) { projects.saveProject() }
    }
}
