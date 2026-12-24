package com.pafoid.skate.editor.commands

import com.pafoid.skate.editor.commands.project.CreateFileCommand
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

class CreateFileCommandTest {

    @Test
    fun `a failed content write removes the empty file and reports the failure`() {
        val logger = mockk<LoggerService>(relaxed = true)
        val file = Files.createTempDirectory("create-file-command").toFile().resolve("NewShader.glsl")
        val command = CreateFileCommand(file.absolutePath, false, logger, "#type vertex") { _, _ -> throw java.io.IOException("disk full") }

        command.execute()

        assertFalse(file.exists(), "EDT-80: no empty file left behind")
        assertFalse(command.wasSuccessful())
        assertNotNull(command.getFailureReason())
    }

    @Test
    fun `execute and undo create file successfully`() {
        val logger = mockk<LoggerService>(relaxed = true)
        val tempDir = Files.createTempDirectory("create-file-command").toFile()
        val file = tempDir.resolve("new-file.txt")
        val command = CreateFileCommand(file.absolutePath, false, logger)

        command.execute()

        assertTrue(file.exists())
        assertTrue(command.wasSuccessful())
        assertNull(command.getFailureReason())

        command.undo()

        assertFalse(file.exists())
        tempDir.deleteRecursively()
    }

    @Test
    fun `undo directory creation does not delete non-empty directory`() {
        val logger = mockk<LoggerService>(relaxed = true)
        val tempDir = Files.createTempDirectory("create-directory-command").toFile()
        val directory = tempDir.resolve("new-folder")
        val childFile = directory.resolve("child.txt")
        val command = CreateFileCommand(directory.absolutePath, true, logger)

        command.execute()
        childFile.writeText("keep")

        command.undo()

        assertTrue(directory.exists())
        assertTrue(childFile.exists())
        tempDir.deleteRecursively()
    }

    @Test
    fun `undo keeps a file written since, and redo accepts it`() {
        val file = Files.createTempDirectory("create-file-command-edited").toFile().resolve("Mover.lua")
        val command = CreateFileCommand(file.absolutePath, false, mockk(relaxed = true))
        command.execute()
        file.writeText("saved since")

        command.undo()
        command.execute()

        assertTrue(command.wasSuccessful())
        assertEquals("saved since", file.readText())
        file.parentFile.deleteRecursively()
    }

    @Test
    fun `execute fails when target already exists`() {
        val logger = mockk<LoggerService>(relaxed = true)
        val tempDir = Files.createTempDirectory("create-file-command-existing").toFile()
        val file = tempDir.resolve("existing.txt")
        file.writeText("existing")
        val command = CreateFileCommand(file.absolutePath, false, logger)

        command.execute()

        assertFalse(command.wasSuccessful())
        assertNotNull(command.getFailureReason())
        assertTrue(file.exists())
        tempDir.deleteRecursively()
    }

    @Test
    fun `execute_WithNestedPath_CreatesMissingParentsAndUndoKeepsDirectories`() {
        val logger = mockk<LoggerService>(relaxed = true)
        val tempDir = Files.createTempDirectory("create-file-command-nested").toFile()
        val nestedFile = tempDir.resolve("nested/path/new-file.txt")
        val command = CreateFileCommand(nestedFile.absolutePath, false, logger)

        command.execute()
        assertTrue(command.wasSuccessful())
        assertNull(command.getFailureReason())
        assertTrue(nestedFile.exists())
        assertTrue(nestedFile.parentFile.exists())

        command.undo()
        assertFalse(nestedFile.exists())
        assertTrue(nestedFile.parentFile.exists())
        tempDir.deleteRecursively()
    }
}
