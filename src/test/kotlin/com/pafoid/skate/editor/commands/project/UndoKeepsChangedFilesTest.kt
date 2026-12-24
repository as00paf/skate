package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.project.Project
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class UndoKeepsChangedFilesTest {
    @TempDir
    lateinit var dir: File

    private fun <C> assertKeepsChanges(command: C, file: File) where C : Command, C : KeepsChangedFiles {
        command.execute()
        file.writeText(EDITED)

        command.undo()
        assertEquals(EDITED, file.readText())
        assertEquals(listOf(file), command.keptFiles)

        command.execute()
        assertEquals(EDITED, file.readText(), "redo")
    }

    @Test
    fun ConfigFile_ChangedSince_IsKept() {
        val file = File(dir, "a.json").apply { writeText("old") }
        assertKeepsChanges(SaveConfigFileCommand(file, "new"), file)
    }

    @Test
    fun DataFile_ChangedSince_IsKept_WithTheSetInUse() {
        val file = File(dir, "game.quests").apply { writeText("raw old") }
        var used = "old"
        val command = EditDataFileCommand(file, "old", "new", { f, text -> f.writeText(text) }, { used = it })
        command.execute()
        command.undo()
        assertEquals("raw old" to "old", file.readText() to used)

        assertKeepsChanges(command, file)
        assertEquals("new", used)
    }

    @Test
    fun GeneratedFracture_WithOneFileChangedSince_KeepsBoth() {
        val obj = File(dir, "a.obj")
        val fracture = File(dir, "a.skfracture")
        assertKeepsChanges(GenerateFractureCommand(obj, "obj", fracture, { it }, { it.name }), fracture)
        assertEquals("obj", obj.readText())
    }

    @Test
    fun CreatedScene_SavedSince_StaysOpenAndOnDisk() {
        val file = File(dir, "Level.scene")
        val scenes = mockk<SceneManager>(relaxed = true)
        every { scenes.createNewScene("Level", dir.path) } answers {
            file.writeText("empty")
            Scene("Level")
        }
        val command = CreateSceneCommand("Level", dir.path, mockk(relaxed = true), scenes)
        assertKeepsChanges(command, file)
        verify(exactly = 0) { scenes.closeScene(any()) }

        file.writeText("empty")
        command.undo()
        assertFalse(file.exists())
    }

    @Test
    fun TestCopyOfAScene_ChangedSince_IsKept() {
        val source = File(dir, "Main.scene").apply { writeText("{}") }
        val project = Project(
            name = "Game",
            projectPath = File(dir, "Game.skateproject").path,
            defaultScene = source.path,
            scenesPath = emptyList(),
        )
        assertKeepsChanges(DuplicateSceneAsTestCommand(project, source, Json), File(dir, "Main_Test.scene"))
    }

    private companion object {
        const val EDITED = "edited since"
    }
}
