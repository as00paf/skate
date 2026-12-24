package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.project.ProjectLifecycle
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ProjectActionHandlerFileOpsTest {
    @AfterEach
    fun resetViews() = EditorViews.reset()

    @TempDir
    lateinit var tempDir: File

    private val eventSystem = EventSystem()
    private var changed = 0
    private var failed: FileSystemEvent.FileSystemOperationFailed? = null

    private fun setup() {
        val engine = mockk<Engine>()
        every { engine.eventSystem } returns eventSystem
        every { engine.logger } returns mockk(relaxed = true)
        every { engine.jobSystem } returns mockk(relaxed = true)
        every { engine.sceneManager } returns mockk(relaxed = true)
        val undoRedoManager = mockk<UndoRedoManager>()
        every { undoRedoManager.executeCommand(any()) } answers { firstArg<Command>().execute() }
        every { undoRedoManager.getUndoCount() } returns 0
        val projects = mockk<ProjectManager>(relaxed = true)

        ProjectLifecycle(
            engine, projects, mockk(relaxed = true), mockk(relaxed = true),
            session = EditorSession(engine, projects, undoRedoManager),
        ).also { it.start() }
        eventSystem.subscribe<FileSystemEvent.FileSystemChangedEvent> { changed++ }
        eventSystem.subscribe<FileSystemEvent.FileSystemOperationFailed> { failed = it }
    }

    @Test
    fun `create file publishes file system changed event when command succeeds`() {
        setup()
        EditorViews.project.createFile(File(tempDir, "created.txt").absolutePath, false)

        assertEquals(1, changed)
        assertEquals(null, failed)
    }

    @Test
    fun `create file writes the requested content (EDT-80 New Shader)`() {
        setup()
        val file = File(tempDir, "Assets/Shaders/NewShader.glsl")
        EditorViews.project.createFile(file.absolutePath, false, "#type vertex")

        assertEquals(1, changed)
        assertEquals("#type vertex", file.readText())
    }

    @Test
    fun `create file publishes operation failed event when target exists`() {
        setup()
        val existing = File(tempDir, "existing.txt").apply { writeText("content") }

        EditorViews.project.createFile(existing.absolutePath, false)

        assertEquals(0, changed)
        assertEquals("create", failed?.operation)
        assertEquals(existing.absolutePath, failed?.path)
    }

    @Test
    fun `rename file publishes operation failed event when target exists`() {
        setup()
        val source = File(tempDir, "source.txt").apply { writeText("source") }
        val target = File(tempDir, "target.txt").apply { writeText("target") }

        EditorViews.project.renameFile(source.absolutePath, target.name)

        assertEquals(0, changed)
        assertEquals("rename", failed?.operation)
        assertNotNull(failed?.reason)
    }

    @Test
    fun `delete file publishes operation failed event when file is missing`() {
        setup()
        val missing = File(tempDir, "missing.txt")

        EditorViews.project.deleteFile(missing.absolutePath)

        assertEquals(0, changed)
        assertEquals("delete", failed?.operation)
    }
}
