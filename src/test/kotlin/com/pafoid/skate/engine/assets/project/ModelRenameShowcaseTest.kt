package com.pafoid.skate.engine.assets.project

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.ProjectFileOps
import com.pafoid.skate.editor.operations.SaveOps
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.pathEchoAssets
import com.pafoid.skate.templates.prefabsOver
import com.pafoid.skate.templates.showcase.FeatureShowcase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ModelRenameShowcaseTest {
    private val dir = createTempDirectory("ast99").toFile()
    private val assetsDir = File(dir, "Assets").apply { mkdirs() }
    private val statue = File(assetsDir, FeatureShowcase.DESTRUCTION_STATUE_FILE)

    @AfterEach
    fun tearDown() {
        runCatching { dir.deleteRecursively() }
    }

    private fun serializer() = Serializer(AssetPaths().apply { projectRoot = dir })

    private fun File.normalized(): String = absoluteFile.normalize().path

    private fun saveShowcase(): File {
        val prefabs = prefabsOver(pathEchoAssets()).apply { projectAssetsDir = assetsDir.path + File.separator }
        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
        return File(dir, "Scenes/${FeatureShowcase.SCENE_NAME}.scene").apply {
            parentFile.mkdirs()
            writeText(serializer().encodeFile(FileKind.SCENE, scene))
        }
    }

    private fun Scene.statuePath(): String =
        requireNotNull(requireNotNull(findFirstByName(FeatureShowcase.DESTRUCTION_STATUE)) { "no statue" }
            .requireComponent<RenderComponent>().model) { "no model" }.path

    private fun statueModelPath(sceneFile: File): String =
        serializer().decodeFile<Scene>(FileKind.SCENE, sceneFile.readText()).statuePath()

    @Test
    fun RenamedShowcaseModel_ReopenedScene_FindsTheModelAtItsNewPath() {
        val sceneFile = saveShowcase()
        val renamed = File(statue.parentFile, "RenamedStatue.obj")
        val registry = AssetRegistry(dir).also { it.scan() }

        assertTrue(registry.move(statue, renamed))

        val path = statueModelPath(sceneFile)
        assertEquals(renamed.normalized(), File(path).normalized(), "the scene follows the rename")
        assertTrue(File(path).isFile)
    }

    @Test
    fun SavedScene_StoresTheModelGuid_NotItsPath_AndLoadsTheAbsolutePath() {
        val sceneFile = saveShowcase()
        val text = sceneFile.readText()
        val guid = requireNotNull(AssetMeta.read(statue)) { "no meta" }.guid.value

        assertTrue(text.contains("\"$guid\""), "the statue's model is saved as its GUID")
        assertFalse(text.contains(FeatureShowcase.DESTRUCTION_STATUE_NAME), "no path to the statue is saved")
        assertEquals(statue.normalized(), File(statueModelPath(sceneFile)).normalized())
    }

    @Test
    fun SaveLoadSave_IsStable() {
        val sceneFile = saveShowcase()
        val first = sceneFile.readText()
        val again = serializer().encodeFile(FileKind.SCENE, serializer().decodeFile<Scene>(FileKind.SCENE, first))
        assertEquals(Json.parseToJsonElement(first), Json.parseToJsonElement(again))
    }

    @Test
    fun EditorSession_RenameWhileTheSceneIsOpen_SaveAndReopen_KeepsTheStatue() {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Renames", dir, settings, prefabs).getOrThrow()
        val root = File(project.projectPath).parentFile
        val statueFile = File(root, "Assets/${FeatureShowcase.DESTRUCTION_STATUE_FILE}")
        assertTrue(statueFile.isFile, "the showcase writes its statue model")

        headlessEditorSession(root).closing { session: EditorSession ->
            val rename = call(session, ProjectFileOps.rename,
                """{"path": "Assets/${FeatureShowcase.DESTRUCTION_STATUE_FILE}", "newName": "RenamedStatue.obj"}""")
            assertTrue(rename is OpResult.Ok, "$rename")
            val save = call(session, SaveOps.saveScene, """{"scene": "${FeatureShowcase.SCENE_NAME}"}""")
            assertTrue(save is OpResult.Ok, "$save")
        }
        val renamed = File(statueFile.parentFile, "RenamedStatue.obj")
        headlessEditorSession(root).closing { session: EditorSession ->
            val path = session.scene(FeatureShowcase.SCENE_NAME).statuePath()
            assertEquals(renamed.normalized(), File(path).normalized())
        }
    }

    private fun call(session: EditorSession, op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun EditorSession.closing(block: (EditorSession) -> Unit) = try { block(this) } finally { close() }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
