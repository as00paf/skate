package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ScriptSaved
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.scripting.ScriptDocument
import com.pafoid.skate.editor.scripting.ScriptTabs
import com.pafoid.skate.editor.scripting.ScriptTemplates
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.WindowControls
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ScriptEditorFilesTest {
    @TempDir
    lateinit var dir: File

    private val events = EventSystem()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val undo = UndoRedoManager(events, logger)
    private val engine = mockk<Engine>(relaxed = true) {
        every { eventSystem } returns events
        every { logger } returns this@ScriptEditorFilesTest.logger
    }
    private val shown = mutableListOf<String>()
    private val errors = mutableListOf<EditorError>()
    private val saved = mutableListOf<ScriptSaved>()
    private val tabs = ScriptTabs()
    private val registry = UnsavedAssetRegistry()

    private fun window(): ScriptEditorWindow {
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
        EditorViews.windows = object : WindowControls by WindowControls.None {
            override fun show(name: String) {
                shown += name
            }
        }
        events.subscribe<EditorError> { errors += it }
        events.subscribe<ScriptSaved> { saved += it }
        return ScriptEditorWindow(engine, mockk(relaxed = true), mockk(relaxed = true), tabs)
            .also { registry.register(it::unsavedAssets) }
    }

    @AfterEach
    fun resetEditorViews() = EditorViews.reset()

    @Test
    fun Write_SavesTheFile_AndAnnouncesIt() {
        val file = File(dir, "a.kts")

        assertTrue(window().write(file, "val x = 1"))

        assertEquals("val x = 1", file.readText())
        assertEquals(listOf(ScriptSaved(file, "val x = 1")), saved, "the VCS status refreshes on it")
    }

    private fun openAndEdit(name: String): File {
        val file = File(dir, name).apply { writeText("old") }
        tabs.open(ScriptDocument.load(file)).edit("new")
        return file
    }

    @Test
    fun UnsavedText_OfEveryTab_IsListedAndSaved_ExceptWhatCannotBeWritten() {
        window()
        val a = openAndEdit("a.lua")
        val b = openAndEdit("b.lua")
        val blocked = openAndEdit("c.lua")
        tabs.open(ScriptDocument.load(File(dir, "clean.lua").apply { writeText("same") }))
        assertTrue(blocked.delete() && blocked.mkdir())

        assertEquals(listOf("a.lua", "b.lua", "c.lua"), registry.unsaved().map { it.name })
        assertEquals(listOf("c.lua"), registry.saveAll().map { it.name })
        assertEquals(listOf("new", "new"), listOf(a.readText(), b.readText()))
        assertEquals("new", tabs.find(blocked)?.text, "the text that could not be saved stays open")
    }

    @Test
    fun Undo_AfterASave_LeavesTheFileAndTheTabAsSaved() {
        window()
        val file = openAndEdit("a.lua")
        registry.saveAll()

        undo.undo()

        assertEquals("new", file.readText())
        assertEquals("new", tabs.find(file)?.text)
        assertFalse(registry.hasUnsaved)
    }

    @Test
    fun UnsavedText_Discarded_ClosesItsTab_AndLeavesTheFile() {
        window()
        val file = openAndEdit("a.lua")

        registry.discardAll()

        assertFalse(registry.hasUnsaved)
        assertTrue(tabs.documents.isEmpty())
        assertEquals("old", file.readText())
    }

    @Test
    fun Create_WritesTheTemplate_AndOpensIt() {
        window().create(dir, "Spin")

        val file = File(dir, requireNotNull(ScriptTemplates.fileName("Spin")))
        assertEquals(ScriptTemplates.template(), file.readText())
        assertEquals(listOf(ScriptEditorWindow.NAME), shown)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun Create_AnInvalidOrTakenName_OpensAnError_AndWritesNothing() {
        val editor = window()
        editor.create(dir, "bad name!")
        val taken = File(dir, requireNotNull(ScriptTemplates.fileName("Spin"))).apply { writeText("mine") }
        editor.create(dir, "Spin")

        val expected = listOf("error.create_script.invalid_name", "error.create_script.exists")
        assertEquals(expected, errors.map { it.messageKey })
        assertEquals("mine", taken.readText())
        assertEquals(0, undo.getUndoCount())
        assertFalse(shown.isNotEmpty() || saved.isNotEmpty())
    }
}
