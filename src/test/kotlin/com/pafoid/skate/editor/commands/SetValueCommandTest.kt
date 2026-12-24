package com.pafoid.skate.editor.commands

import com.pafoid.skate.editor.commands.objects.LockToggleCommand
import com.pafoid.skate.editor.commands.objects.RenameGameObjectCommand
import com.pafoid.skate.editor.commands.objects.SetGameObjectTagCommand
import com.pafoid.skate.editor.commands.project.SetPauseMenuEntryShownCommand
import com.pafoid.skate.editor.commands.project.SetPhysicsRateCommand
import com.pafoid.skate.editor.commands.project.SetProjectSplashCommand
import com.pafoid.skate.editor.commands.project.SetProjectTargetFpsCommand
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class SetValueCommandTest {

    private fun project() = Project(name = "P", projectPath = "", defaultScene = "", scenesPath = emptyList())

    @Test
    fun ExecuteSetsTheNewValue_UndoTheOld_RedoTheNewAgain() {
        var value = 1
        val command = KeyedSetValueCommand("command.environment.set_sun_intensity", "Sun", value, 5) { value = it }

        command.execute()
        assertEquals(5, value)
        command.undo()
        assertEquals(1, value)
        command.execute()
        assertEquals(5, value)
        assertEquals("Sun", command.getTargetName())
        assertFalse(command.isNoOp)
    }

    @Test
    fun SameValue_IsANoOp() {
        assertTrue(KeyedSetValueCommand("command.environment.set_sun_intensity", null, 2f, 2f) { }.isNoOp)
    }

    @Test
    fun SideEffect_RunsOnExecuteAndOnUndo() {
        val project = project().apply { physicsFPS = 60 }
        val applied = mutableListOf<Int>()
        val command = SetPhysicsRateCommand(project, 120) { applied += it }

        command.execute()
        command.undo()

        assertEquals(listOf(120, 60), applied)
        assertEquals(60, project.physicsFPS)
        assertEquals("P", command.getTargetName())
    }

    @Test
    fun NewValueIsNormalisedBeforeTheNoOpCheck() {
        val project = project().apply { targetFps = 0 }
        val command = SetProjectTargetFpsCommand(project, 1000)

        command.execute()

        assertEquals(Project.normalizedTargetFps(1000), project.targetFps)
        assertTrue(SetProjectTargetFpsCommand(project, 1000).isNoOp)
    }

    @Test
    fun TwoValueCommand_SetsAndRestoresBoth() {
        val project = project().apply { splashPath = "a.png"; splashSeconds = 2f }
        val command = SetProjectSplashCommand(project, "b.png", 3f)

        command.execute()
        assertEquals("b.png" to 3f, project.splashPath to project.splashSeconds)
        command.undo()
        assertEquals("a.png" to 2f, project.splashPath to project.splashSeconds)
    }

    @Test
    fun GameObjectCommands_TargetTheObjectsCurrentName() {
        val go = GameObject("Box")
        val lock = LockToggleCommand(go, true)
        val rename = RenameGameObjectCommand(go, "Crate", "Box")

        lock.execute()
        rename.execute()

        assertTrue(go.isLocked)
        assertEquals("Crate", lock.getTargetName())
        rename.undo()
        lock.undo()
        assertFalse(go.isLocked)
        assertEquals("Box", go.name)
    }

    @Test
    fun GameObjectTag_IsSetAndRestored() {
        val go = GameObject("Box").apply { tag = "Old" }
        val command = SetGameObjectTagCommand(go, "New")

        command.execute()
        assertEquals("New", go.tag)
        assertEquals("Box", command.getTargetName())
        command.undo()
        assertEquals("Old", go.tag)
    }

    @Test
    fun PauseMenuEntry_UnknownEntryIsANoOp_KnownEntryHidesAndShowsAgain() {
        val dir: File = createTempDirectory("edt198").toFile()
        try {
            val store = GameSettingsStore(File(dir, "game.settings.json"), mockk<LoggerService>(relaxed = true))
            val entry = PauseMenu.HIDEABLE_ENTRIES.first()

            assertTrue(SetPauseMenuEntryShownCommand(store, "no-such-row", false).isNoOp)
            assertTrue(SetPauseMenuEntryShownCommand(store, entry, true).isNoOp)

            val hide = SetPauseMenuEntryShownCommand(store, entry, false)
            assertFalse(hide.isNoOp)
            hide.execute()
            assertTrue(entry in store.settings.hiddenEntries)
            hide.undo()
            assertFalse(entry in store.settings.hiddenEntries)
        } finally {
            dir.deleteRecursively()
        }
    }
}
