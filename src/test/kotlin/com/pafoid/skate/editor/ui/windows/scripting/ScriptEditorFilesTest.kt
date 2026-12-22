package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ScriptSaved
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.scripting.ScriptTemplates
import com.pafoid.skate.editor.systems.UndoRedoManager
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

/** The script editor writes and creates files through `script.save` on the editor's session, one undo step each. */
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

    private fun window(): ScriptEditorWindow {
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
        EditorViews.windows = object : WindowControls by WindowControls.None {
            override fun show(name: String) {
                shown += name
            }
        }
        events.subscribe<EditorError> { errors += it }
        events.subscribe<ScriptSaved> { saved += it }
        return ScriptEditorWindow(engine, mockk(relaxed = true), mockk(relaxed = true))
    }

    @AfterEach
    fun resetEditorViews() = EditorViews.reset()

    @Test
    fun Write_SavesTheFile_AsOneUndoStep_AndAnnouncesIt() {
        val file = File(dir, "a.kts")

        assertTrue(window().write(file, "val x = 1"))

        assertEquals("val x = 1", file.readText())
        assertEquals(1, undo.getUndoCount())
        assertEquals(listOf(ScriptSaved(file, "val x = 1")), saved, "the VCS status refreshes on it")
    }

    @Test
    fun Create_WritesTheTemplate_AndOpensIt() {
        window().create(dir, "Spin")

        val file = File(dir, ScriptTemplates.fileName("Spin")!!)
        assertEquals(ScriptTemplates.template(), file.readText())
        assertEquals(1, undo.getUndoCount())
        assertEquals(listOf(ScriptEditorWindow.NAME), shown)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun Create_AnInvalidOrTakenName_OpensAnError_AndWritesNothing() {
        val editor = window()
        editor.create(dir, "bad name!")
        val taken = File(dir, ScriptTemplates.fileName("Spin")!!).apply { writeText("mine") }
        editor.create(dir, "Spin")

        val expected = listOf("error.create_script.invalid_name", "error.create_script.exists")
        assertEquals(expected, errors.map { it.messageKey })
        assertEquals("mine", taken.readText())
        assertEquals(0, undo.getUndoCount())
        assertFalse(shown.isNotEmpty() || saved.isNotEmpty())
    }
}
