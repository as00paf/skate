package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File
import kotlin.io.path.createTempDirectory

class DiskRefusalTest {
    private val dir = createTempDirectory("skate-disk-refusal").toFile()
    private val projectFile = ProjectCreator(Serializer())
        .create(
            "Disk", dir, NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false),
            PrefabsGenerator(Engine(), loadAssets = false),
        ).getOrThrow().getProjectFile().absoluteFile
    private val session = headlessEditorSession(projectFile)
    private val main = session.scenes.single().name
    private val sceneFile = session.scenes.single().sourceFile.orFail()

    @AfterEach
    fun cleanup() {
        session.close()
        dir.deleteRecursively()
    }

    private fun invoke(op: Operation<*>, args: String, on: EditorSession) =
        op.invoke(on, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String, on: EditorSession = session) {
        val result = invoke(op, args, on)
        assertTrue(result is OpResult.Ok && !result.hasErrors, "${op.id} $args: $result")
    }

    private fun refused(op: Operation<*>, args: String): String {
        val result = invoke(op, args, session)
        return (result as? OpResult.Failed)?.message ?: error("${op.id} $args was not refused: $result")
    }

    private fun saveRefused(): String = assertThrows<OpFailure> { session.save() }.message.orEmpty()

    private fun assertNames(message: String, vararg parts: String) =
        parts.forEach { assertTrue(it in message, "'$it' is not in: $message") }

    private fun otherProgram(change: (EditorSession) -> Unit) {
        val other = headlessEditorSession(projectFile)
        change(other)
        other.save()
        other.close()
    }

    private fun create(name: String, on: EditorSession = session, scene: String = main) =
        ok(EntityOps.create, """{"scene":"$scene","name":"$name"}""", on)

    private fun setFps(fps: Int, on: EditorSession = session) =
        ok(ProjectSettingsOps.setTargetFps, """{"fps":$fps}""", on)

    private fun open(name: String) = session.scene(main).children.any { it.name == name }

    private fun onDisk(name: String) = "\"$name\"" in sceneFile.readText()

    private fun projectOnDisk(): Project = ProjectFileReader.read(session.engine.serializer, projectFile)

    @Test
    fun SavingASceneAnotherProgramChanged_IsRefused_AndBothWaysOnWork() {
        otherProgram { create("FromCli", it) }
        create("Mine")

        assertNames(
            saveRefused(), "Scenes/$main.scene", "scene.reload with scene '$main'",
            "scene.save with scene '$main' and overwrite true",
        )
        assertNames(refused(SaveOps.saveScene, """{"scene":"$main"}"""), "Scenes/$main.scene")
        assertTrue(onDisk("FromCli") && !onDisk("Mine") && session.hasChanges)

        ok(SaveOps.reloadScene, """{"scene":"$main"}""")
        assertTrue(open("FromCli") && !open("Mine") && !session.hasChanges)
        create("Again")
        session.save()
        assertTrue(onDisk("FromCli") && onDisk("Again"))

        otherProgram { create("Later", it) }
        create("Last")
        saveRefused()
        ok(SaveOps.saveScene, """{"scene":"$main","overwrite":true}""")
        assertTrue(onDisk("Last") && !onDisk("Later"))
        create("After")
        session.save()
        assertTrue(onDisk("After"))
    }

    @Test
    fun SavingAProjectFileAnotherProgramChanged_IsRefused_AndBothWaysOnWork() {
        otherProgram {
            setFps(30, it)
            ok(SceneOps.create, """{"name":"Level2"}""", it)
        }
        setFps(60)

        assertNames(saveRefused(), "Disk.skateproject", "project.reload", "project.save with overwrite true")
        assertNames(refused(SaveOps.saveProject, "{}"), "Disk.skateproject")
        assertEquals(30, projectOnDisk().targetFps)

        ok(SaveOps.reloadProject, "{}")
        assertEquals(30, session.project.targetFps)
        assertTrue(session.scenes.any { it.name == "Level2" })
        setFps(0)
        session.save()
        assertEquals(0, projectOnDisk().targetFps)

        otherProgram { setFps(90, it) }
        setFps(60)
        saveRefused()
        ok(SaveOps.saveProject, """{"overwrite":true}""")
        assertEquals(60, projectOnDisk().targetFps)
        setFps(120)
        session.save()
        assertEquals(120, projectOnDisk().targetFps)
    }

    @Test
    fun ARefusedSave_WritesNoneOfTheFiles() {
        ok(SceneOps.create, """{"name":"Second"}""")
        session.save()
        otherProgram {
            create("Theirs", it, "Second")
            setFps(30, it)
        }
        create("Mine")
        create("Mine", scene = "Second")
        setFps(60)

        assertNames(saveRefused(), "Scenes/Second.scene", "Disk.skateproject")
        assertFalse(onDisk("Mine"))
    }

    @Test
    fun AFileWithNothingToSave_IsNotRefused() {
        create("Mine")
        ok(SaveOps.saveScene, """{"scene":"$main"}""")
        otherProgram {
            create("FromCli", it)
            setFps(30, it)
        }
        ok(SceneOps.create, """{"name":"Second"}""")
        session.save()

        assertTrue(onDisk("FromCli"))
        assertEquals(30, projectOnDisk().targetFps)
        assertEquals(2, projectOnDisk().scenesPath.size)
    }

    @Test
    fun AnEditThatWritesTheProjectAtOnce_IsRefusedBeforeItChangesAnything() {
        ok(AudioOps.editBuses, """{"audio":{"musicVolume":0.25}}""")
        otherProgram { setFps(30, it) }
        val undoCount = session.undoRedo.getUndoCount()

        refused(AudioOps.editBuses, """{"audio":{"musicVolume":0.5}}""")
        assertThrows<OpFailure> { session.undo() }
        assertEquals(0.25f, session.project.gameplaySettings.audio.musicVolume)
        refused(InputSettingsOps.setDeadZones, """{"deadZones":{"leftStick":{"inner":0.31}}}""")
        assertEquals(0.15f, session.project.gameplaySettings.inputMappings.deadZones.leftStick.inner)
        assertEquals(undoCount, session.undoRedo.getUndoCount())

        ok(SaveOps.reloadProject, "{}")
        ok(InputSettingsOps.setDeadZones, """{"deadZones":{"leftStick":{"inner":0.31}}}""")
        assertEquals(30, projectOnDisk().targetFps)
        assertEquals(0.31f, projectOnDisk().gameplaySettings.inputMappings.deadZones.leftStick.inner)
    }

    @Test
    fun OtherWaysToWriteTheScene_AreRefusedToo() {
        ok(SceneOps.rename, """{"scene":"$main","newName":"Renamed"}""")
        val renamed = session.scene("Renamed").sourceFile.orFail()
        otherProgram { create("FromCli", it, "Renamed") }
        val theirs = renamed.readText()
        create("Mine", scene = "Renamed")
        session.undo()

        assertThrows<OpFailure> { session.undo() }
        refused(SceneOps.rename, """{"scene":"Renamed","newName":"Other"}""")
        refused(SceneOps.saveAs, """{"scene":"Renamed","path":"Scenes/Renamed.scene"}""")
        refused(SceneOps.duplicateAsTest, """{"scene":"Renamed"}""")
        session.scene("Renamed").isDirty = true
        refused(ProjectLifecycleOps.close, "{}")
        assertEquals(theirs, renamed.readText())
        assertEquals(listOf(renamed.name), File(renamed.parent).list().orEmpty().filter { it.endsWith(".scene") })
    }

    @Test
    fun SavingAPrefabAnotherProgramChanged_IsRefused_AndBothWaysOnWork() {
        val file = File(projectFile.parentFile, "Assets/Prefabs/Crate.prefab")
        val tab = "Crate (Prefab)"
        create("Crate")
        ok(PrefabOps.create, """{"scene":"$main","entity":"Crate"}""")
        session.save()
        session.engine.sceneManager.openPrefab(file).orFail()
        fun otherAdds(name: String) = otherProgram {
            it.engine.sceneManager.openPrefab(file).orFail()
            create(name, it, tab)
        }
        fun holds(name: String) = "\"$name\"" in file.readText()

        otherAdds("FromCli")
        create("Mine", scene = tab)
        assertNames(
            saveRefused(), "Assets/Prefabs/Crate.prefab", "scene.reload with scene '$tab'",
            "scene.save with scene '$tab' and overwrite true",
        )
        refused(SaveOps.saveScene, """{"scene":"$tab"}""")
        assertTrue(holds("FromCli") && !holds("Mine"))

        ok(SaveOps.reloadScene, """{"scene":"$tab"}""")
        assertFalse(session.hasChanges)
        create("Again", scene = tab)
        session.save()
        assertTrue(holds("FromCli") && holds("Again"))

        otherAdds("Later")
        create("Last", scene = tab)
        saveRefused()
        ok(SaveOps.saveScene, """{"scene":"$tab","overwrite":true}""")
        assertTrue(holds("Last") && !holds("Later"))
        create("After", scene = tab)
        session.save()
        assertTrue(holds("After"))
    }

    @Test
    fun UndoAfterAProjectReload_ChangesTheInputSettingsInUse() {
        fun mappings() = session.project.gameplaySettings.inputMappings
        val confirm = mappings().bindings.overrides["ui.confirm"]
        val rumble = mappings().rumbleProfiles
        ok(InputSettingsOps.setDeadZones, """{"deadZones":{"leftStick":{"inner":0.31}}}""")
        ok(InputSettingsOps.setRumbleProfiles, """{"profiles":[{"id":"hit"}]}""")
        ok(InputSettingsOps.editBindings, """{"kind":"clear","action":"ui.confirm"}""")
        otherProgram { setFps(30, it) }
        ok(SaveOps.reloadProject, "{}")
        assertTrue(mappings().bindings.overrides["ui.confirm"] != confirm)

        session.undo()
        assertEquals(confirm, mappings().bindings.overrides["ui.confirm"])
        session.undo()
        assertEquals(rumble, mappings().rumbleProfiles)
        session.undo()
        assertEquals(0.15f, mappings().deadZones.leftStick.inner)
        assertSame(mappings(), session.engine.systemManager.getSystem<InputSystem>()?.mappings)
        session.redo()
        assertEquals(0.31f, mappings().deadZones.leftStick.inner)
        assertEquals(30, session.project.targetFps)
    }

    @Test
    fun ReloadingAFileThatCannotBeRead_KeepsTheOpenScene() {
        create("Mine")
        sceneFile.writeText("{ broken")

        assertNames(refused(SaveOps.reloadScene, """{"scene":"$main"}"""), sceneFile.path)
        assertTrue(open("Mine") && session.hasChanges)
    }
}
