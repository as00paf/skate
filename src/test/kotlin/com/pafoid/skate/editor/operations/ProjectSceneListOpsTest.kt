package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.TestScenes
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ProjectSceneListOpsTest {
    private val dir = createTempDirectory("skate-scene-list").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("ListProj", dir, settings, prefabs).getOrThrow()
        File(project.projectPath)
    }
    private val scenesDir = ProjectLayout.scenesDir(projectFile.parentFile)
    private val sessions = mutableListOf<EditorSession>()
    private val session by lazy { open() }
    private val main by lazy { session.scenes.first().name }

    @AfterEach
    fun cleanup() {
        sessions.forEach { it.close() }
        runCatching { dir.deleteRecursively() }
    }

    private fun open(): EditorSession = headlessEditorSession(projectFile.parentFile).also { sessions += it }

    private fun call(op: Operation<*>, args: String, on: EditorSession = session): OpResult =
        op.invoke(on, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String, on: EditorSession = session): OpResult.Ok {
        val result = call(op, args, on)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return result as OpResult.Ok
    }

    private fun failure(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun listed(on: EditorSession = session) = on.project.scenesPath.map { File(it).name }

    private fun save() {
        session.save()
        session.engine.sceneManager.flushSaves()
    }

    private fun orphanWarnings() =
        validateProject(projectFile).warnings.filter { "not in the project's scene list" in it }

    @Test
    fun SceneCreate_ListsTheScene_SoTheNextSessionOpensAndDeletesIt() {
        ok(SceneOps.create, """{"name":"Second"}""")
        assertEquals(listOf("$main.scene", "Second.scene"), listed())
        save()
        assertTrue(orphanWarnings().isEmpty(), orphanWarnings().toString())

        val next = open()
        assertTrue(next.scenes.any { it.name == "Second" }, next.scenes.map { it.name }.toString())
        ok(SceneOps.delete, """{"scene":"Second"}""", next)
        assertFalse(File(scenesDir, "Second.scene").exists())
        assertEquals(listOf("$main.scene"), listed(next))
    }

    @Test
    fun SceneCreate_Undo_TakesTheSceneOutOfTheList() {
        ok(SceneOps.create, """{"name":"Undone"}""")
        assertTrue(session.undo())
        assertEquals(listOf("$main.scene"), listed())
        assertFalse(File(scenesDir, "Undone.scene").exists())
    }

    @Test
    fun SceneRename_MovesTheFile_TheListEntry_AndTheDefaultScene() {
        ok(SceneOps.rename, """{"scene":"$main","newName":"Level1"}""")
        session.engine.sceneManager.flushSaves()

        assertTrue(File(scenesDir, "Level1.scene").isFile, "renamed file in the scenes folder")
        assertFalse(File(scenesDir, "$main.scene").exists(), "old file removed")
        assertFalse(File(projectFile, "Level1.scene").exists())
        assertEquals(listOf("Level1.scene"), listed())
        assertEquals("Level1.scene", File(session.project.defaultScene).name)
        save()
        val report = validateProject(projectFile)
        assertTrue(report.isValid && report.warnings.none { "scene" in it.lowercase() }, report.toString())

        assertTrue(session.undo())
        session.engine.sceneManager.flushSaves()
        assertEquals(listOf("$main.scene"), listed())
        assertEquals("$main.scene", File(session.project.defaultScene).name)
        assertTrue(File(scenesDir, "$main.scene").isFile)
        assertFalse(File(scenesDir, "Level1.scene").exists())
    }

    @Test
    fun SceneDelete_OfTheDefaultScene_MakesTheFirstRemainingSceneTheDefault() {
        ok(SceneOps.create, """{"name":"Second"}""")
        ok(SceneOps.delete, """{"scene":"$main"}""")

        assertFalse(File(scenesDir, "$main.scene").exists())
        assertEquals(listOf("Second.scene"), listed())
        assertEquals("Second.scene", File(session.project.defaultScene).name)
        assertTrue(session.hasChanges, "the project file must be saved")
        save()
        assertTrue(validateProject(projectFile).isValid, validateProject(projectFile).toString())
    }

    @Test
    fun SceneSaveAs_ListsAFileInTheScenesFolder_NotACopyElsewhere() {
        ok(SceneOps.saveAs, """{"scene":"$main","path":"${File(dir, "copies/Backup").invariantSeparatorsPath}"}""")
        assertEquals(listOf("$main.scene"), listed(), "a copy outside the scenes folder is not a project scene")

        val level2 = File(scenesDir, "Level2.scene").invariantSeparatorsPath
        ok(SceneOps.saveAs, """{"scene":"Backup","path":"$level2"}""")
        assertEquals(listOf("$main.scene", "Level2.scene"), listed())
        assertTrue(session.hasChanges)
    }

    @Test
    fun SceneSaveAs_ToARelativePath_OfAProjectOpenedAsDot_ListsTheScene() {
        val dotted = headlessEditorSession(File(projectFile.parentFile, ".")).also { sessions += it }
        val source = dotted.scenes.first().name
        ok(SceneOps.saveAs, """{"scene":"$source","path":"Scenes/Copy"}""", dotted)

        assertTrue(File(scenesDir, "Copy.scene").isFile, "a relative path is in the project folder")
        assertEquals(listOf("$source.scene", "Copy.scene"), listed(dotted))
        assertTrue(dotted.hasChanges, "the project file must be saved")
    }

    @Test
    fun Validate_WarnsAboutAnOrphanSceneFile_AndProjectAddSceneListsIt() {
        session.engine.sceneManager.flushSaves()
        File(scenesDir, "$main.scene").copyTo(File(scenesDir, "levels/Orphan.scene"))
        val warning = orphanWarnings().single()
        assertTrue("Scenes/levels/Orphan.scene" in warning && "project.addScene" in warning, warning)

        assertTrue(ok(ProjectSettingsOps.addScene, """{"scene":"Scenes/levels/Orphan.scene"}""").changed)
        assertEquals(listOf("$main.scene", "Orphan.scene"), listed())
        val again = ok(ProjectSettingsOps.addScene, """{"scene":"Scenes/levels/Orphan.scene"}""")
        assertFalse(again.changed, "already listed")
        save()
        assertTrue(orphanWarnings().isEmpty(), orphanWarnings().toString())

        assertTrue(session.undo())
        assertEquals(listOf("$main.scene"), listed())
    }

    @Test
    fun ProjectAddScene_TakesABareName_AndRefusesMissingInvalidOrOutsideFiles() {
        session.engine.sceneManager.flushSaves()
        File(scenesDir, "$main.scene").copyTo(File(scenesDir, "Extra.scene"))
        assertTrue(ok(ProjectSettingsOps.addScene, """{"scene":"Extra"}""").changed)
        assertEquals(listOf("$main.scene", "Extra.scene"), listed())

        assertTrue("not found" in failure(ProjectSettingsOps.addScene, """{"scene":"Missing"}"""))
        File(scenesDir, "Broken.scene").writeText("{ not a scene")
        assertTrue("not a valid scene" in failure(ProjectSettingsOps.addScene, """{"scene":"Broken"}"""))
        val outside = File(dir, "Outside.scene").also { File(scenesDir, "$main.scene").copyTo(it) }
        val outsideArgs = """{"scene":"${outside.invariantSeparatorsPath}"}"""
        assertTrue("outside the project" in failure(ProjectSettingsOps.addScene, outsideArgs))
        assertTrue("not a .scene file" in failure(ProjectSettingsOps.addScene, """{"scene":"Assets/x.png"}"""))
    }

    private fun isTest(name: String) = TestScenes.isTest(session.project, File(scenesDir, "$name.scene"))

    private fun packedScenes(args: String): List<String> {
        val out = File(dir, "pack-${System.nanoTime()}")
        val extra = if (args.isEmpty()) "" else ",$args"
        val outDir = out.invariantSeparatorsPath
        ok(ExportOps.export, """{"target":"PACK_ONLY","outputDir":"$outDir","onlyReferenced":false$extra}""")
        return scenesIn(out)
    }

    private fun scenesIn(out: File): List<String> =
        Json.parseToJsonElement(File(out, "manifest.json").readText()).jsonObject.getValue("entries").jsonArray
            .map { it.jsonObject.getValue("path").jsonPrimitive.content }.filter { it.endsWith(".scene") }

    @Test
    fun TestScenes_AddSceneAndSaveAsFlagTheScene_AndUndoClearsIt() {
        ok(SceneOps.saveAs, """{"scene":"$main","path":"Scenes/Race","test":true}""")
        assertTrue(isTest("Race"))
        assertTrue(session.undo())
        assertFalse(isTest("Race"))

        File(scenesDir, "$main.scene").copyTo(File(scenesDir, "Orphan.scene"))
        assertTrue(ok(ProjectSettingsOps.addScene, """{"scene":"Orphan","test":true}""").changed)
        assertTrue(isTest("Orphan"))
        assertFalse(ok(ProjectSettingsOps.addScene, """{"scene":"Orphan","test":true}""").changed)
        assertTrue(ok(ProjectSettingsOps.setSceneTest, """{"scene":"Orphan","test":false}""").changed)
        assertFalse(isTest("Orphan"))
        assertTrue("not in the project" in failure(ProjectSettingsOps.setSceneTest, """{"scene":"Nope","test":true}"""))
        val elsewhere = File(dir, "x/Out").invariantSeparatorsPath
        val message = failure(SceneOps.saveAs, """{"scene":"Race","path":"$elsewhere","test":true}""")
        assertTrue("test scene is a scene of the project" in message, message)
    }

    @Test
    fun TestScenes_AreStoredRelativeToTheProject_AndFollowARename() {
        ok(SceneOps.create, """{"name":"Race"}""")
        assertTrue(ok(ProjectSettingsOps.setSceneTest, """{"scene":"Race","test":true}""").changed)
        assertEquals(listOf("Scenes/Race.scene"), session.project.testScenes)
        save()
        val saved = Json.parseToJsonElement(projectFile.readText()).jsonObject.getValue("testScenes").jsonArray
        assertEquals(listOf("Scenes/Race.scene"), saved.map { it.jsonPrimitive.content })

        val next = open()
        assertTrue(TestScenes.isTest(next.project, File(scenesDir, "Race.scene")))
        ok(SceneOps.rename, """{"scene":"Race","newName":"Sprint"}""", next)
        assertEquals(listOf("Scenes/Sprint.scene"), next.project.testScenes)
    }

    @Test
    fun TestScenes_AnAbsolutePath_FlagsNothing() {
        session.project.testScenes = listOf(File(scenesDir, "$main.scene").absolutePath)
        assertFalse(isTest(main))
    }

    @Test
    fun DefaultSceneAndTestFlag_TakeTheSceneByNameFileNameOrPath() {
        ok(SceneOps.create, """{"name":"Title"}""")
        val absolute = File(scenesDir, "Title.scene").invariantSeparatorsPath
        for (scene in listOf("Title", "Title.scene", "Scenes/Title.scene", absolute)) {
            assertTrue(ok(ProjectSettingsOps.setDefaultScene, """{"scene":"$scene"}""").changed, scene)
            assertEquals("Title.scene", File(session.project.defaultScene).name)
            assertTrue(session.undo())
            assertTrue(ok(ProjectSettingsOps.setSceneTest, """{"scene":"$scene","test":true}""").changed, scene)
            assertTrue(isTest("Title"))
            assertTrue(session.undo())
        }
        val elsewhere = failure(ProjectSettingsOps.setDefaultScene, """{"scene":"Other/Title.scene"}""")
        assertTrue("not in the project" in elsewhere, elsewhere)
    }

    @Test
    fun TestScenes_DuplicateAsTestCopiesTheSceneAsATestScene() {
        ok(SceneOps.duplicateAsTest, """{"scene":"$main"}""")
        assertEquals(listOf("$main.scene", "${main}_Test.scene"), listed())
        assertTrue(isTest("${main}_Test"))
    }

    @Test
    fun TestScenes_ExportSkipsFlaggedScenesUnlessExcludedScenesSaysOtherwise() {
        session.engine.sceneManager.flushSaves()
        File(scenesDir, "$main.scene").copyTo(File(scenesDir, "Race.scene"))
        ok(ProjectSettingsOps.addScene, """{"scene":"Race","test":true}""")

        assertEquals(listOf("Scenes/$main.scene"), packedScenes(""))
        assertEquals(listOf("Scenes/$main.scene", "Scenes/Race.scene"), packedScenes("\"excludedScenes\":\"\""))
    }

    @Test
    fun Pack_HoldsTheScenesAnExportHolds() {
        session.engine.sceneManager.flushSaves()
        listOf("Race", "Snow").forEach { File(scenesDir, "$main.scene").copyTo(File(scenesDir, "$it.scene")) }
        ok(ProjectSettingsOps.addScene, """{"scene":"Race","test":true}""")
        ok(ProjectSettingsOps.addScene, """{"scene":"Snow"}""")

        fun packed(op: Operation<*>, args: String): List<String> {
            ok(op, args)
            return scenesIn(File(dir, "ListProj/Builds"))
        }
        val exported = packed(ExportOps.export, """{"target":"PACK_ONLY"}""")
        assertEquals(listOf("Scenes/$main.scene", "Scenes/Snow.scene"), exported)
        assertEquals(exported, packed(QueryOps.pack, "{}"))
        val withoutSnow = packed(QueryOps.pack, """{"excludedScenes":"Snow"}""")
        assertEquals(listOf("Scenes/$main.scene", "Scenes/Race.scene"), withoutSnow)
        val unknown = failure(QueryOps.pack, """{"excludedScenes":"Nope"}""")
        assertTrue("no scene 'Nope'" in unknown, unknown)
    }

    @Test
    fun Export_ExcludedScenes_TakeNamesAndPaths() {
        session.engine.sceneManager.flushSaves()
        val source = File(scenesDir, "$main.scene")
        source.copyTo(File(scenesDir, "Race.scene"))
        source.copyTo(File(dir, "ListProj/Extra/Snow.scene"))
        val absolute = File(scenesDir, "Race.scene").invariantSeparatorsPath
        for (race in listOf("Race", "Race.scene", "Scenes/Race.scene", absolute)) {
            assertEquals(listOf("Scenes/$main.scene"), packedScenes("\"excludedScenes\":\"$race, Snow\""), race)
        }
    }

    @Test
    fun Export_ExcludedScenes_FailOnAnUnknownAnAmbiguousAndTheDefaultScene() {
        session.engine.sceneManager.flushSaves()
        val source = File(scenesDir, "$main.scene")
        source.copyTo(File(scenesDir, "Race.scene"))
        source.copyTo(File(dir, "ListProj/Extra/Race.scene"))
        val out = File(dir, "refused")
        fun refused(scenes: String) = failure(
            ExportOps.export,
            """{"target":"PACK_ONLY","outputDir":"${out.invariantSeparatorsPath}","excludedScenes":"$scenes"}""",
        )

        val unknown = refused("Scenes/Race.scene,Nope,Other/Race.scene")
        assertTrue("no scene 'Nope', 'Other/Race.scene'" in unknown, unknown)
        val ambiguous = refused("Race")
        assertTrue("Extra/Race.scene" in ambiguous && "Scenes/Race.scene" in ambiguous, ambiguous)
        assertTrue("default scene" in refused(main))
        assertFalse(out.exists())
        val packed = packedScenes("\"excludedScenes\":\"Scenes/Race.scene\"")
        assertEquals(listOf("Extra/Race.scene", "Scenes/$main.scene"), packed)
    }

    @Test
    fun SceneNamedTwice_IsNotGuessed() {
        val source = File(scenesDir, "$main.scene").also { session.engine.sceneManager.flushSaves() }
        listOf("Scenes/Race.scene", "Extra/Race.scene").forEach {
            source.copyTo(File(dir, "ListProj/$it"))
            ok(ProjectSettingsOps.addScene, """{"scene":"$it"}""")
        }
        val ambiguous = failure(ProjectSettingsOps.setSceneTest, """{"scene":"Race","test":true}""")
        assertTrue("give the path" in ambiguous, ambiguous)
        ok(ProjectSettingsOps.setSceneTest, """{"scene":"Extra/Race.scene","test":true}""")
        assertEquals(listOf("Extra/Race.scene"), session.project.testScenes)
    }
}
