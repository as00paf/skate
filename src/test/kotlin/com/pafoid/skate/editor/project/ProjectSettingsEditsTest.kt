package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.operations.InputSettingsOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.operations.ReplaySettingsOps
import com.pafoid.skate.editor.operations.SaveOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.editor.ui.windows.input.DeadZoneEditSession
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ProjectSettingsEditsTest {
    private val dir = createTempDirectory("skate-settings-edits").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }
    private val locale = session.engine.gameLocale
    private val edits = ProjectSettingsEdits(session.undoRedo, session.engine.eventSystem) { locale.store }

    init {
        val args = """{"name":"Cancelled","folder":"${dir.invariantSeparatorsPath}","template":"${EmptyTemplate.ID}",
            "copyEngineDefaults":false}"""
        val created = ProjectLifecycleOps.create.invoke(session, Json.parseToJsonElement(args).jsonObject)
        assertTrue(created is OpResult.Ok, "$created")
        session.save()
        val gameSettings = gameSettingsFileIn(session.project.getProjectDirectory())
        locale.attach(GameSettingsStore(gameSettings, session.engine.logger))
    }

    @AfterEach
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun <A> edit(op: Operation<A>, args: A) = edits.record {
        val result = session.run(op, args)
        assertTrue(result is OpResult.Ok, "${op.id}: $result")
    }

    private fun save() = session.run(SaveOps.saveProject, SaveOps.ProjectTarget())

    private fun inMemory() = session.engine.serializer.encodeFile(FileKind.PROJECT, session.project)

    private fun onDisk(): Map<String, String> = session.projectFile.parentFile.listFiles().orEmpty()
        .filter(File::isFile).associate { it.name to it.readText() }

    private fun changeInnerDeadZone(value: Float) = edits.record {
        val zones = session.project.gameplaySettings.inputMappings.deadZones
        val gesture = DeadZoneEditSession { session.run(InputSettingsOps.setDeadZones, it) }
        gesture.begin(zones)
        zones.leftStick.inner = value
        gesture.end(zones, edited = true, label = "Left stick")
    }

    private fun changeEveryPage() {
        edit(ProjectSettingsOps.setMetadata, ProjectSettingsOps.Metadata("Other", "9.9", "Changed"))
        edit(ProjectSettingsOps.setGameLanguage, "fr")
        edit(ProjectSettingsOps.setPauseMenuEntryShown, ProjectSettingsOps.PauseEntry(PauseMenu.RESTART, false))
        edit(ProjectSettingsOps.setTargetFps, 30)
        edit(ProjectSettingsOps.setPhysicsRate, 120)
        edit(ProjectSettingsOps.setCollisionLayers, CollisionLayerTable().withPair(0, 0, false))
        edit(ProjectSettingsOps.setMsaaSamples, 8)
        edit(ProjectSettingsOps.setRandomSeed, 1234L)
        edit(ReplaySettingsOps.setReplaySettings, ReplayOptions(seconds = 90f))
        edit(ProjectSettingsOps.setNetConfig, NetConfig(maxPlayers = 7))
        edit(ProjectSettingsOps.setSteamSettings, SteamSettings(enabled = true))
        edit(ProjectSettingsOps.setOnlineSettings, OnlineSettings(gameId = "my-game"))
        edit(ProjectSettingsOps.setAndroidSettings, AndroidSettings(packageId = "com.example.other"))
        changeInnerDeadZone(0.4f)
    }

    @Test
    fun Cancel_AfterAChangeOnEveryPage_LeavesTheProjectItsFilesAndTheHistoryAsTheyWere() {
        val memory = inMemory()
        val files = onDisk()
        val history = session.undoRedo.getUndoHistory()

        changeEveryPage()

        assertNotEquals(memory, inMemory())
        assertEquals("fr", locale.strings.locale)
        assertEquals(files, onDisk())
        assertTrue(edits.hasChanges)

        edits.cancel()

        assertEquals(memory, inMemory())
        assertEquals("en", locale.strings.locale)
        assertEquals(files, onDisk())
        assertEquals(history, session.undoRedo.getUndoHistory())
        assertFalse(edits.hasChanges)
    }

    @Test
    fun Cancel_AfterApply_GoesBackToTheAppliedValues() {
        edit(ProjectSettingsOps.setTargetFps, 30)
        edit(ProjectSettingsOps.setGameLanguage, "fr")
        edits.keep()
        save()
        val files = onDisk()
        assertFalse(edits.hasChanges)
        assertTrue(files.getValue("game.settings.json").contains("fr"))

        edit(ProjectSettingsOps.setTargetFps, 120)
        edit(ProjectSettingsOps.setGameLanguage, "en")
        edits.cancel()

        assertEquals(30, session.project.targetFps)
        assertEquals("fr", locale.strings.locale)
        assertEquals(files, onDisk())
    }

    @Test
    fun Cancel_KeepsWhatWasChangedOutsideTheWindow_AndSkipsWhatWasUndone() {
        edit(ProjectSettingsOps.setTargetFps, 30)
        edit(ProjectSettingsOps.setPhysicsRate, 120)
        session.undo()
        session.run(ProjectSettingsOps.setSolverIterations, 25)

        edits.cancel()
        session.redo()

        assertEquals(0, session.project.targetFps)
        assertEquals(60, session.project.physicsFPS)
        assertEquals(25, session.project.physicsSolverIterations)
    }

    @Test
    fun Cancel_AfterTheProjectWasLoadedAgain_KeepsTheLoadedValues() {
        edit(ProjectSettingsOps.setTargetFps, 30)
        save()
        edit(ProjectSettingsOps.setTargetFps, 120)
        session.run(SaveOps.reloadProject, Unit)

        edits.cancel()

        assertEquals(30, session.project.targetFps)
    }

    @Test
    fun Cancel_WhenPlayPutsTheHistoryBack_TheCancelledEditsAreNotInIt() {
        edit(ProjectSettingsOps.setTargetFps, 30)
        val setAside = session.undoRedo.takeHistory()

        edits.cancel()
        session.undoRedo.restoreHistory(setAside)

        assertFalse(edits.hasChanges)
        assertTrue(session.undoRedo.getUndoHistory().none { it.getDisplayName().contains("TargetFps") })
    }
}
