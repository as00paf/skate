package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.project.DiskWatch
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.DiskConflicts
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.SceneAutosave
import com.pafoid.skate.editor.systems.SceneEdits
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.systems.UnsavedProject
import com.pafoid.skate.editor.systems.UnsavedScenes
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class DiskChangesTest {
    private val dir = createTempDirectory("skate-disk-changes").toFile()
    private val projectFile = ProjectCreator(Serializer())
        .create(
            "Disk", dir, NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false),
            PrefabsGenerator(Engine(), loadAssets = false),
        ).getOrThrow().getProjectFile().absoluteFile
    private val session = run {
        val engine = Engine(referenceOnlyAssets = true)
        val projects = ProjectManager(engine)
        assertTrue(projects.openProjectFile(projectFile), projects.lastError)
        val edits = SceneEdits(engine.sceneManager, engine.eventSystem)
        val undo = UndoRedoManager(engine.eventSystem, engine.logger, edits)
        EditorSession(engine, projects, undo)
    }
    private val main = session.scenes.single().name
    private val sceneFile = session.scenes.single().sourceFile.orFail()
    private var settled = {}
    private val conflicts = DiskConflicts { settled() }
    private val reloaded = mutableListOf<String>()
    private var busy = false
    private var now = 0L
    private var beforeLook = {}
    private val immediate = object : StepExecutor {
        override fun background(block: () -> Unit) {
            beforeLook()
            block()
        }

        override fun main(block: () -> Unit) = block()
    }
    private val watch = DiskWatch(session.disk, immediate, { busy }, { now })

    init {
        session.disk.ask = conflicts::ask
        session.disk.onReloaded = { reloaded += it.name }
    }

    @AfterEach
    fun cleanup() {
        session.close()
        dir.deleteRecursively()
    }

    private fun ok(op: Operation<*>, args: String, on: EditorSession = session) {
        val result = op.invoke(on, Json.parseToJsonElement(args).jsonObject)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
    }

    private fun otherProgram(change: (EditorSession) -> Unit) {
        val other = headlessEditorSession(projectFile)
        change(other)
        other.save()
        other.close()
    }

    private fun create(name: String, on: EditorSession = session) =
        ok(EntityOps.create, """{"scene":"$main","name":"$name"}""", on)

    private fun save() = ok(SaveOps.saveScene, """{"scene":"$main"}""").also { finishWrites() }

    private fun saveProject() = ok(SaveOps.saveProject, "{}")

    private fun finishWrites() {
        val deadline = System.nanoTime() + 30_000_000_000L
        while (session.engine.sceneManager.isWritingScenes && System.nanoTime() < deadline) {
            session.engine.jobSystem.update()
            Thread.sleep(2)
        }
    }

    private fun look() {
        now += 10_000
        watch.update()
    }

    private fun scene(): Scene = session.scene(main)

    private fun open(name: String) = scene().children.any { it.name == name }

    private fun onDisk(name: String) = "\"$name\"" in sceneFile.readText()

    private fun projectOnDisk(): Project = ProjectFileReader.read(session.engine.serializer, projectFile)

    @Test
    fun SavingASceneAnotherProgramChanged_AsksBeforeItWrites() {
        otherProgram { create("FromCli", it) }
        create("Mine")

        save()
        assertEquals(sceneFile, conflicts.current?.file)
        conflicts.cancel()
        assertTrue(onDisk("FromCli") && !onDisk("Mine") && scene().isDirty)

        save()
        otherProgram { create("Later", it) }
        conflicts.keepMine()
        assertTrue(onDisk("Later"), "this version was not in the question")
        conflicts.keepMine()
        finishWrites()
        assertTrue(onDisk("Mine") && !onDisk("FromCli") && !scene().isDirty)

        create("Again")
        save()
        assertNull(conflicts.current)
        assertTrue(onDisk("Again"))
    }

    @Test
    fun LoadTheirs_ShowsTheirScene_AndUndoStillWorksOnIt() {
        create("Shared")
        save()
        otherProgram { create("FromCli", it) }
        create("Mine")
        save()
        conflicts.loadTheirs()

        assertTrue(open("FromCli") && !open("Mine") && !scene().isDirty)
        assertEquals(scene(), session.engine.sceneManager.currentScene)
        assertEquals(listOf(sceneFile.name), reloaded)

        create("Next")
        session.undo()
        assertFalse(open("Next") || scene().isDirty)
        save()
        assertNull(conflicts.current)
    }

    @Test
    fun SavingAProjectFileAnotherProgramChanged_AsksBeforeItWrites() {
        ok(SceneOps.create, """{"name":"Mine"}""")
        val current = session.engine.sceneManager.currentScene
        otherProgram {
            ok(ProjectSettingsOps.setTargetFps, """{"fps":30}""", it)
            ok(SceneOps.create, """{"name":"Level2"}""", it)
        }
        saveProject()
        assertEquals(projectFile, conflicts.current?.file)
        conflicts.cancel()
        assertEquals(30, projectOnDisk().targetFps)

        ok(ProjectSettingsOps.setTargetFps, """{"fps":60}""")
        saveProject()
        conflicts.loadTheirs()
        assertEquals(30, session.project.targetFps)
        assertTrue(session.scenes.any { it.name == "Level2" })
        assertEquals(current, session.engine.sceneManager.currentScene)
        session.undo()
        assertEquals(0, session.project.targetFps)

        otherProgram { ok(ProjectSettingsOps.setTargetFps, """{"fps":90}""", it) }
        saveProject()
        conflicts.keepMine()
        assertEquals(0, projectOnDisk().targetFps)
        saveProject()
        assertNull(conflicts.current)
    }

    private fun prefabWithAnInstance(): File {
        create("Crate")
        ok(PrefabOps.create, """{"scene":"$main","entity":"Crate"}""")
        ok(PrefabOps.spawn, """{"scene":"$main","prefab":"Assets/Prefabs/Crate.prefab"}""")
        save()
        return File(projectFile.parentFile, "Assets/Prefabs/Crate.prefab")
    }

    private fun addToPrefab(name: String, on: EditorSession = session) =
        ok(EntityOps.create, """{"scene":"$PREFAB_TAB","name":"$name"}""", on)

    private fun otherProgramAddsToPrefab(file: File, name: String) = otherProgram {
        it.engine.sceneManager.openPrefab(file).orFail()
        addToPrefab(name, it)
    }

    private fun prefabParts() = session.scene(PREFAB_TAB).prefabRoot.orFail().children.map { it.name }

    private fun instanceParts() =
        session.engine.sceneManager.prefabInstancesOf("Crate").single().children.map { it.name }

    @Test
    fun SavingAPrefabAnotherProgramChanged_AsksBeforeItWrites() {
        val file = prefabWithAnInstance()
        session.engine.sceneManager.openPrefab(file).orFail()
        otherProgramAddsToPrefab(file, "FromCli")
        addToPrefab("Mine")

        ok(SaveOps.saveScene, """{"scene":"$PREFAB_TAB"}""")
        assertEquals(file, conflicts.current?.file)
        conflicts.cancel()
        assertTrue("\"FromCli\"" in file.readText() && "\"Mine\"" !in file.readText())

        session.save()
        conflicts.loadTheirs()
        assertEquals(listOf("FromCli"), prefabParts())
        assertEquals(listOf("FromCli"), instanceParts())
        assertFalse(session.scene(PREFAB_TAB).isDirty)
        assertEquals(session.scene(PREFAB_TAB), session.engine.sceneManager.currentScene)

        otherProgramAddsToPrefab(file, "Later")
        addToPrefab("Mine")
        session.save()
        while (conflicts.current != null) conflicts.keepMine()
        finishWrites()
        assertEquals(listOf("FromCli", "Mine"), instanceParts())
        assertTrue("\"Mine\"" in file.readText() && "\"Later\"" !in file.readText())

        addToPrefab("Again")
        session.save()
        assertNull(conflicts.current)
        assertTrue("\"Again\"" in file.readText())
    }

    @Test
    fun AnOpenPrefabChangedOnDisk_IsLoadedOrAskedAbout() {
        val file = prefabWithAnInstance()
        session.engine.sceneManager.openPrefab(file).orFail()
        addToPrefab("First")
        session.save()
        save()
        look()
        assertEquals(emptyList<String>(), reloaded)

        otherProgramAddsToPrefab(file, "FromCli")
        look()
        assertEquals(listOf("First", "FromCli"), prefabParts())
        assertEquals(listOf(file.name), reloaded)
        assertTrue("FromCli" in instanceParts() && !scene().isDirty)
        session.undo()
        assertEquals(listOf("FromCli"), prefabParts())

        otherProgramAddsToPrefab(file, "Later")
        look()
        assertEquals(file, conflicts.current?.file)
    }

    @Test
    fun UndoAndRedoOfARename_AskBeforeTheyReplaceTheirScene() {
        ok(SceneOps.rename, """{"scene":"$main","newName":"Renamed"}""")
        finishWrites()
        val renamed = File(sceneFile.parentFile, "Renamed.scene")
        fun otherAdds(name: String, scene: String) =
            otherProgram { ok(EntityOps.create, """{"scene":"$scene","name":"$name"}""", it) }

        otherAdds("FromCli", "Renamed")
        session.undoRedo.undo()
        assertEquals(renamed, conflicts.current?.file)
        assertTrue("\"FromCli\"" in renamed.readText() && !sceneFile.exists())
        conflicts.cancel()
        assertEquals("Renamed", session.scenes.single().name)

        session.undoRedo.undoTo(0)
        conflicts.loadTheirs()
        session.undoRedo.undo()
        finishWrites()
        assertNull(conflicts.current)
        assertTrue(onDisk("FromCli") && !renamed.exists())

        otherAdds("Later", main)
        session.undoRedo.redoTo(0)
        assertEquals(sceneFile, conflicts.current?.file)
        assertTrue(onDisk("Later") && !renamed.exists())
        conflicts.keepMine()
        finishWrites()
        assertEquals("Renamed", session.scenes.single().name)
        assertTrue("\"FromCli\"" in renamed.readText() && "\"Later\"" !in renamed.readText())
        assertFalse(sceneFile.exists())
    }

    @Test
    fun SaveAll_AsksForEachFile_ThenTheCloseGoesOn() {
        val projects = session.projects
        val registry = UnsavedAssetRegistry()
        registry.register(
            UnsavedScenes.source({ session.scenes }, Scene::name) {
                session.run(SaveOps.saveScene, SaveOps.SceneTarget(it.name, it))
            },
        )
        registry.register(
            UnsavedProject.source({ "Disk" }, { projects.isProjectDirty }, ::saveProject, {}),
        )
        val guard = CloseGuard(registry)
        settled = { if (guard.pending != null && guard.unsaved().isEmpty()) guard.saveAll() }
        otherProgram {
            create("FromCli", it)
            ok(ProjectSettingsOps.setTargetFps, """{"fps":30}""", it)
        }
        create("Mine")
        projects.isProjectDirty = true
        var closed = false

        guard.request(CloseTarget.PROJECT) { closed = true }
        guard.saveAll()
        assertTrue(onDisk("FromCli"))
        assertEquals(30, projectOnDisk().targetFps)
        conflicts.loadTheirs()
        assertFalse(closed)
        conflicts.keepMine()

        assertTrue(closed)
        assertTrue(open("FromCli"))
        assertEquals(0, projectOnDisk().targetFps)
    }

    @Test
    fun TheEditorsOwnWrites_NeverAsk() {
        look()
        create("One")
        ok(SaveOps.saveScene, """{"scene":"$main"}""")
        create("Two")
        save()
        look()
        ok(ProjectSettingsOps.setTargetFps, """{"fps":30}""")
        saveProject()
        look()
        ok(SceneOps.create, """{"name":"Second"}""")
        ok(EntityOps.create, """{"scene":"Second","name":"Thing"}""")
        ok(SceneOps.rename, """{"scene":"Second","newName":"Third"}""")
        finishWrites()
        look()
        ok(SaveOps.saveScene, """{"scene":"Third"}""")
        ok(SceneOps.duplicateAsTest, """{"scene":"$main"}""")
        finishWrites()
        look()
        ok(ProjectSettingsOps.setTargetFps, """{"fps":60}""")
        beforeLook = ::saveProject
        look()
        beforeLook = {}
        saveProject()
        look()

        assertNull(conflicts.current)
        assertEquals(emptyList<String>(), reloaded)
    }

    @Test
    fun ASceneAddedHere_KeepsTheScenesAnotherProgramAdded() {
        otherProgram {
            ok(SceneOps.create, """{"name":"Theirs"}""", it)
            ok(ProjectSettingsOps.setTargetFps, """{"fps":30}""", it)
        }
        ok(SceneOps.create, """{"name":"Mine"}""")

        assertEquals(listOf(main, "Mine", "Theirs"), projectOnDisk().scenesPath.map { File(it).nameWithoutExtension })
        look()
        assertNull(conflicts.current, "nothing of the user's is unsaved")
        assertEquals(30, session.project.targetFps)
    }

    @Test
    fun AChangeOnDisk_IsLoadedOrAskedAbout_OnceTheEditorIsIdle() {
        look()
        otherProgram { create("FromCli", it) }
        busy = true
        look()
        assertFalse(open("FromCli"))
        busy = false
        look()
        assertTrue(open("FromCli"))
        assertEquals(listOf(sceneFile.name), reloaded)

        create("Mine")
        otherProgram { create("Later", it) }
        look()
        assertTrue(conflicts.current != null)
        conflicts.cancel()
        look()
        assertNull(conflicts.current, "one question for each version on disk")
        assertTrue(open("Mine") && onDisk("Later"))
        save()
        assertTrue(conflicts.current != null)
        conflicts.cancel()

        otherProgram { create("Last", it) }
        save()
        conflicts.cancel()
        look()
        assertNull(conflicts.current, "the save asked about this version")
    }

    @Test
    fun AFileThatCannotBeRead_KeepsTheOpenScene() {
        create("Mine")
        sceneFile.writeText("{ broken")
        save()
        conflicts.loadTheirs()
        assertTrue(open("Mine") && scene().isDirty)
        save()
        conflicts.keepMine()
        finishWrites()
        assertTrue(onDisk("Mine"))
    }

    @Test
    fun AMergeThatWroteConflictMarkers_IsReportedOnce_AndTheResolvedFileIsLoaded() {
        look()
        create("Shared")
        save()
        look()
        val resolved = sceneFile.readText()
        val errors = mutableListOf<String>()
        session.engine.eventSystem.subscribe<EditorError> { errors += it.detail.orEmpty() }
        sceneFile.writeText("<<<<<<< HEAD\n$resolved=======\n$resolved>>>>>>> feature\n")
        look()
        look()
        assertTrue("conflict markers" in errors.single(), errors.toString())
        assertTrue(open("Shared"))
        assertNull(conflicts.current)

        sceneFile.writeText(resolved.replace("Shared", "Theirs"))
        look()
        assertTrue(open("Theirs") && errors.size == 1)

        val project = projectFile.readText()
        projectFile.writeText("<<<<<<< HEAD\n$project=======\n$project>>>>>>> feature\n")
        look()
        assertTrue("conflict markers" in errors.last(), errors.toString())
    }

    @Test
    fun Autosave_LeavesAFileAnotherProgramChanged() {
        var minutes = 0L
        val settings = EditorSettings(autoSaveEnabled = true, autorSaveIntervalMinutes = 1)
        val autosave = SceneAutosave(
            session.engine, session.projects, session.undoRedo, { settings }, { false }, { minutes * 60_000L },
        ).apply { mayWrite = session.disk::mayWrite }
        otherProgram { create("FromCli", it) }
        create("Mine")
        autosave.update()
        minutes = 1
        repeat(200) { autosave.update() }
        finishWrites()

        assertTrue(onDisk("FromCli") && !onDisk("Mine") && scene().isDirty)
    }

    private companion object {
        const val PREFAB_TAB = "Crate (Prefab)"
    }
}
