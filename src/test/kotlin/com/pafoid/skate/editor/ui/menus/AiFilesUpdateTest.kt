package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.templates.AiKit
import com.pafoid.skate.templates.AiKitUpdater
import com.pafoid.skate.templates.FallingBlocksTemplate
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AiFilesUpdateTest {
    @TempDir
    lateinit var dir: File

    private val events = EventSystem()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val strings =
        StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
    private var fsChanges = 0
    private val toasts = mutableListOf<Pair<String, Boolean>>()
    private val printed get() = logger.logs.map { it.message to it.level }

    private fun update(projectDir: File?): AiFilesUpdate {
        val project = mockk<Project> { every { name } returns "Demo" }
        val projects = mockk<ProjectManager>(relaxed = true) {
            every { getProjectDirectory() } returns projectDir
            every { currentProject } returns project.takeIf { projectDir != null }
        }
        events.subscribe<FileSystemEvent.FileSystemChangedEvent> { fsChanges++ }
        val session = EditorSession(mockk(relaxed = true), projects, UndoRedoManager(events, logger))
        session.toast = { message, error -> toasts += message to error }
        return AiFilesUpdate(session, events, logger, strings)
    }

    @Test
    fun Update_UpdatesTheKit_KeepsChangedFiles_AndReportsIt() {
        AiKit.write(dir, "Demo", FallingBlocksTemplate.ID)
        File(dir, "CLAUDE.md").delete()
        val skill = ".claude/skills/skate-physics/SKILL.md"
        File(dir, skill).writeText("my notes")
        update(dir).run()

        assertTrue(File(dir, "CLAUDE.md").isFile, "a missing kit file is written again")
        assertEquals("my notes", File(dir, skill).readText(), "a file the user changed is kept (no force)")
        assertTrue(File(dir, skill + AiKitUpdater.NEW_SUFFIX).isFile)
        val unchanged = AiKit.render("Demo", FallingBlocksTemplate.ID).size - 2
        assertEquals(
            listOf(
                strings.getString("msg.ai_files.updated", 1, unchanged, 0) to LogLevel.INFO,
                strings.getString("msg.ai_files.kept", skill) to LogLevel.WARN,
            ),
            printed,
        )
        assertEquals(listOf(strings.getString("toast.ai_files.kept", 1) to false), toasts, "seen without the Console")
        assertEquals(1, fsChanges)
    }

    @Test
    fun Update_OnACurrentKit_ReportsNothingChanged_WithoutRefreshingTheBrowser() {
        AiKit.write(dir, "Demo", FallingBlocksTemplate.ID)
        val result = update(dir).run()

        assertTrue(result is OpResult.Ok)
        val all = AiKit.render("Demo", FallingBlocksTemplate.ID).size
        assertEquals(listOf(strings.getString("msg.ai_files.updated", 0, all, 0) to LogLevel.INFO), printed)
        assertEquals(listOf(printed.single().first to false), toasts)
        assertEquals(0, fsChanges)
    }

    @Test
    fun Update_WithoutAProject_LogsTheFailure() {
        val result = update(null).run()

        assertTrue(result is OpResult.Failed)
        assertEquals(strings.getString("msg.ai_files.failed", "No project is open") to LogLevel.ERROR, printed.last())
    }
}
