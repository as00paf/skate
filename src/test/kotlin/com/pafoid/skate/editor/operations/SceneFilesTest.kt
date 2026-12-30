package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.DeleteSceneCommand
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.systems.UnsavedScenes
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import kotlin.io.path.createTempDirectory

class SceneFilesTest {
    private val dir = createTempDirectory("skate-scene-files").toFile()
    private val root: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Files", dir, settings, prefabs).getOrThrow()
        File(project.projectPath).absoluteFile.parentFile
    }
    private val listed = File(ProjectLayout.scenesDir(root), "Race.scene")
    private val extra = File(root, "Extra/Race.scene")
    private val session: EditorSession = run {
        val setup = headlessEditorSession(root)
        ok(SceneOps.create, """{"name":"Race"}""", setup)
        setup.saveNow()
        listed.copyTo(extra)
        ok(ProjectSettingsOps.addScene, """{"scene":"Extra/Race.scene"}""", setup)
        setup.saveNow()
        setup.close()
        headlessEditorSession(root)
    }

    @AfterEach
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String, on: EditorSession = session): OpResult =
        op.invoke(on, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String, on: EditorSession = session) {
        val result = call(op, args, on)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
    }

    private fun EditorSession.saveNow() {
        save()
        engine.sceneManager.flushSaves()
    }

    private fun sceneAt(file: File): Scene =
        session.scenes[session.project.scenesPath.indexOfFirst { File(it).canonicalFile == file.canonicalFile }]

    private fun Scene.edit(name: String) = apply {
        addChild(GameObject(name))
        isDirty = true
    }

    private fun File.has(name: String) = "\"$name\"" in readText()

    @Test
    fun ASceneOutsideTheScenesFolder_IsSavedToItsOwnFile_NotOverItsNamesake() {
        sceneAt(extra).edit("InExtra")
        session.saveNow()

        assertTrue(extra.has("InExtra"))
        assertFalse(listed.has("InExtra"))
    }

    private fun failure(op: Operation<*>, args: String): String =
        (call(op, args) as? OpResult.Failed)?.message ?: error("${op.id} $args did not fail")

    private fun listedFiles() = session.project.scenesPath.map { File(it).relativeTo(root).invariantSeparatorsPath }

    @Test
    fun Save_ByFile_WritesThatScene_AndAnAmbiguousNameIsRefused() {
        sceneAt(extra).edit("InExtra")
        val message = failure(SaveOps.saveScene, """{"scene":"Race"}""")
        assertTrue("Scenes/Race.scene" in message && "Extra/Race.scene" in message, message)

        ok(SaveOps.saveScene, """{"scene":"Extra/Race.scene"}""")
        session.engine.sceneManager.flushSaves()
        assertTrue(extra.has("InExtra"))
        assertFalse(listed.has("InExtra"))
    }

    @Test
    fun ClosingTheProject_AfterStop_SavesToTheScenesOwnFile() {
        val scene = sceneAt(extra).edit("InExtra")
        ScenePlaySnapshot.capture(scene, session.engine.serializer)
            .restore(session.engine.sceneManager, session.engine.serializer, scene)
        session.projects.closeProject()

        assertTrue(extra.has("InExtra"))
        assertFalse(listed.has("InExtra"))
    }

    @Test
    fun ACopyOfAProjectWithAbsoluteScenePaths_ChangesOnlyItsOwnFiles() {
        val projectFile = session.projectFile
        val scenes = JsonArray(listOf(listed, extra).map { JsonPrimitive(it.absolutePath) })
        val stored = Json.parseToJsonElement(projectFile.readText()).jsonObject
        val absolute = JsonObject(stored + mapOf("scenesPath" to scenes, "defaultScene" to scenes.first()))
        projectFile.writeText(absolute.toString())
        val before = listOf(listed.readText(), extra.readText())
        val copyRoot = File(dir, "Copy").also { root.copyRecursively(it) }
        val copy = headlessEditorSession(copyRoot)

        ok(EntityOps.create, """{"scene":"Extra/Race.scene","name":"InCopy"}""", copy)
        copy.saveNow()
        ok(SceneOps.delete, """{"scene":"Scenes/Race.scene"}""", copy)
        copy.close()

        assertTrue(File(copyRoot, "Extra/Race.scene").has("InCopy"))
        assertFalse(File(copyRoot, "Scenes/Race.scene").exists())
        assertEquals(before, listOf(listed.readText(), extra.readText()))
    }

    private fun closeWithBothUnsaved(): CloseGuard {
        sceneAt(listed).edit("InListed")
        sceneAt(extra).edit("InExtra")
        val registry = UnsavedAssetRegistry()
        registry.register(
            UnsavedScenes.source({ session.scenes }, session::sceneRef) {
                session.run(SaveOps.saveScene, SaveOps.SceneTarget(it.name, it))
            },
        )
        return CloseGuard(registry).apply { request(CloseTarget.PROJECT) { session.projects.closeProject() } }
    }

    @Test
    fun ClosingWithTwoUnsavedScenesOfOneName_ListsBothByFile_AndSaveAllSavesEachToItsOwn() {
        val guard = closeWithBothUnsaved()
        assertEquals(listOf("Extra/Race.scene", "Scenes/Race.scene"), guard.unsaved().map { it.name })

        assertTrue(guard.saveAll())
        assertFalse(session.projects.hasProject())
        assertTrue(extra.has("InExtra") && listed.has("InListed"))
        assertFalse(extra.has("InListed") || listed.has("InExtra"))
    }

    @Test
    fun DiscardingTwoUnsavedScenesOfOneName_WritesNeither() {
        val before = listOf(listed.readText(), extra.readText())
        closeWithBothUnsaved().discard()

        assertFalse(session.projects.hasProject())
        assertEquals(before, listOf(listed.readText(), extra.readText()))
    }

    @Test
    fun ASceneWithoutAFile_IsNotSavedOverAFileOfItsName() {
        val before = listed.readText()
        val scene = Scene("Race").edit("New")
        session.engine.sceneManager.openScenes += scene
        assertTrue(session.run(SaveOps.saveScene, SaveOps.SceneTarget("Race", scene)) is OpResult.Failed)
        assertTrue(scene.isDirty)
        assertEquals(before, listed.readText())
    }

    @Test
    fun Rename_StaysInTheScenesFolder_TakesItsMasksAlong_AndUndoes() {
        val mask = File(root, "Extra/Race.scene.foliage/a/0.png").apply { parentFile.mkdirs() }.apply { writeText("m") }
        ok(SceneOps.rename, """{"scene":"Extra/Race.scene","newName":"Cup"}""")
        assertTrue(File(root, "Extra/Cup.scene").isFile && File(root, "Extra/Cup.scene.foliage/a/0.png").isFile)
        assertFalse(extra.exists())
        assertTrue(listed.isFile)
        assertEquals("Extra/Cup.scene", listedFiles().last())

        assertTrue(session.undo())
        assertTrue(extra.isFile && mask.isFile && listed.isFile)
        assertEquals("Extra/Race.scene", listedFiles().last())
    }

    @Test
    fun Rename_OntoAnotherFile_IsRefused_AndChangesNothing() {
        val other = File(root, "Extra/Cup.scene").apply { writeText("other") }
        val scene = sceneAt(extra)
        val message = failure(SceneOps.rename, """{"scene":"Extra/Race.scene","newName":"Cup"}""")
        assertTrue("already exists" in message, message)
        assertEquals("other", other.readText())
        assertEquals("Race", scene.name)
        assertTrue(extra.isFile)
        assertEquals(0, session.undoRedo.getUndoCount())
    }

    @Test
    fun SaveAs_ReplacesAFileOnlyWhenAsked_AndNeverAnOpenScenes() {
        val other = File(root, "Extra/Cup.scene").apply { writeText("other") }
        val scene = sceneAt(extra).edit("InExtra")
        assertTrue("already exists" in failure(SceneOps.saveAs, """{"scene":"Extra/Race.scene","path":"Extra/Cup"}"""))
        val open = failure(SceneOps.saveAs, """{"scene":"Extra/Race.scene","path":"Scenes/Race","overwrite":true}""")
        assertTrue("open scene" in open, open)
        assertEquals("other", other.readText())

        ok(SceneOps.saveAs, """{"scene":"Extra/Race.scene","path":"Extra/Cup","overwrite":true}""")
        scene.edit("Later")
        session.saveNow()
        assertTrue(other.has("InExtra") && other.has("Later"))
        assertFalse(extra.has("InExtra"))
    }

    @Test
    fun DuplicateAsTest_CopiesTheScenesOwnFile_AndTheCopyHasItsOwnName() {
        sceneAt(extra).edit("InExtra")
        ok(SceneOps.duplicateAsTest, """{"scene":"Extra/Race.scene"}""")
        val copy = File(root, "Extra/Race_Test.scene")
        assertTrue(copy.has("InExtra"))
        session.saveNow()
        val next = headlessEditorSession(root)
        val names = next.scenes.map { it.name }
        next.close()
        assertTrue("Race_Test" in names, names.toString())
    }

    @Test
    fun Delete_RemovesTheScenesOwnFile() {
        ok(SceneOps.delete, """{"scene":"Extra/Race.scene"}""")
        assertFalse(extra.exists())
        assertTrue(listed.isFile)
        assertFalse("Extra/Race.scene" in listedFiles())
    }

    @Test
    fun Delete_TakesTheMetaFileAlong_AndUndoBringsBothBack() {
        sceneAt(extra).edit("InExtra")
        session.saveNow()
        val sidecar = AssetMeta.sidecarOf(extra)
        val guid = AssetMeta.readOrCreate(extra).guid
        val text = extra.readText()
        val before = listedFiles()
        val engine = session.engine
        val delete = DeleteSceneCommand(sceneAt(extra), session.projects, engine.sceneManager, engine.logger)

        session.execute(delete)
        assertFalse(extra.exists())
        assertFalse(sidecar.exists())
        assertFalse("Extra/Race.scene" in listedFiles())

        delete.undo()
        assertEquals(text, extra.readText())
        assertEquals(guid, AssetMeta.read(extra)?.guid)
        assertEquals(before, listedFiles())
    }

    @Test
    fun AMovedFileOrFolder_IsWhereItsOpenSceneSaves_AlsoAfterUndo() {
        val scene = sceneAt(extra)
        ok(ProjectFileOps.move, """{"path":"Extra","targetDir":"Assets"}""")
        val moved = File(root, "Assets/Extra/Race.scene")
        assertEquals("Assets/Extra/Race.scene", listedFiles().last())
        scene.edit("Moved")
        session.saveNow()
        assertTrue(moved.has("Moved"))
        assertFalse(extra.exists())

        assertTrue(session.undo())
        scene.edit("Back")
        session.saveNow()
        assertTrue(extra.has("Back"))
        assertFalse(moved.exists())
    }

    private fun otherSpellingOf(real: File): File? {
        val short = File(real.parentFile, real.name.uppercase().take(6) + "~1")
        if (short.isDirectory) return short
        return runCatching { Files.createSymbolicLink(File(dir, "link").toPath(), real.toPath()).toFile() }.getOrNull()
    }

    @Test
    fun AMovedOrRenamedFolder_IsFollowed_WhenTheProjectWasOpenedThroughAnotherSpelling() {
        val real = File(dir, "LongProjectFolder")
        root.copyRecursively(real)
        val opened = otherSpellingOf(real)
        assumeTrue(opened != null && opened.canonicalFile != opened.absoluteFile, "no 8.3 names or symlinks here")
        val other = headlessEditorSession(checkNotNull(opened))
        try {
            val scene = other.scenes[other.project.scenesPath.indexOfFirst { "Extra" in it }]
            fun assertAt(path: String) {
                val file = File(opened, path).absoluteFile
                assertEquals(file, scene.sourceFile)
                assertEquals(file.path, other.project.scenesPath.last())
            }
            ok(ProjectFileOps.move, """{"path":"Extra","targetDir":"Assets"}""", other)
            assertAt("Assets/Extra/Race.scene")
            ok(ProjectFileOps.rename, """{"path":"Assets/Extra","newName":"More"}""", other)
            assertAt("Assets/More/Race.scene")
            scene.edit("Moved")
            other.saveNow()
            assertTrue(File(real, "Assets/More/Race.scene").has("Moved"))
            assertFalse(File(real, "Extra").exists())

            assertTrue(other.undo() && other.undo())
            assertAt("Extra/Race.scene")
        } finally {
            other.close()
        }
    }
}
