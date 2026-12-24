package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.assetstore.StorePaths
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.SOUND_LOOP_START_KEY
import com.pafoid.skate.engine.audio.readSoundImportSettings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory

/** The asset and import operations on a headless session, as the CLI and MCP server run them. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AssetOpsTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-asset-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("AssetOps", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val root get() = projectFile.parentFile
    private val session by lazy { headlessEditorSession(root) }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String): OpResult = op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): JsonObject {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return (result as OpResult.Ok).data as? JsonObject ?: JsonObject(emptyMap())
    }

    private fun failed(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun png(path: String): File = File(root, path).also { file ->
        file.parentFile.mkdirs()
        ImageIO.write(BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB), "png", file)
    }

    @Test
    fun TextureImport_WritesTheMeta_KeepsTheOtherKeys_AndUndoes() {
        val texture = png("Assets/Textures/ops_grid.png")
        val out = ok(AssetOps.setTextureImport, """{"path": "Assets/Textures/ops_grid.png", "settings": {"texture.srgb": false, "texture.filter": "POINT"}}""")

        val saved = TextureImportSettings.read(texture)
        assertFalse(saved.srgb)
        assertEquals("POINT", saved.filter.name)
        assertEquals(TextureImportSettings().mipmaps, saved.mipmaps, "keys not given are kept")
        assertEquals(
            "false",
            out.getValue("settings").jsonObject.getValue(TextureImportSettings.SRGB).jsonPrimitive.content,
        )
        assertNotNull(AssetMeta.read(texture)?.guid, "registered with a GUID")

        assertTrue(session.undo())
        assertEquals(TextureImportSettings(), TextureImportSettings.read(texture))
    }

    @Test
    fun ImportSettings_RefuseUnknownKeys_WrongFileKinds_AndPathsOutsideTheProject() {
        png("Assets/Textures/ops_other.png")
        assertTrue(failed(AssetOps.setTextureImport, """{"path": "Assets/Textures/ops_other.png", "settings": {"texture.nope": 1}}""").contains("Unknown texture setting"))
        assertTrue(failed(AssetOps.setSoundImport, """{"path": "Assets/Textures/ops_other.png", "settings": {}}""").contains("not a sound"))
        assertTrue(failed(AssetOps.setTextureImport, """{"path": "../elsewhere.png", "settings": {}}""").contains("outside the project"))
        assertTrue(failed(AssetOps.setTextureImport, """{"path": "Assets/Textures/missing.png", "settings": {}}""").contains("not found"))
    }

    @Test
    fun SoundImport_WritesTheLoopStart() {
        val sound = File(root, "Assets/Sounds/ops_hit.wav").apply { parentFile.mkdirs(); writeBytes(ByteArray(64)) }
        ok(AssetOps.setSoundImport, """{"path": "Assets/Sounds/ops_hit.wav", "settings": {"$SOUND_LOOP_START_KEY": 0.5}}""")
        assertEquals(0.5f, readSoundImportSettings(sound).loopStart)
    }

    @Test
    fun SaveConfigFile_WritesTheFile_SameTextIsUnchanged_UndoDeletesANewFile() {
        val file = File(root, "Assets/Data/ops.config.json")
        val first = ok(AssetOps.saveConfigFile, """{"path": "Assets/Data/ops.config.json", "text": "{\"a\": 1}"}""")
        assertTrue(first.getValue("changed").jsonPrimitive.content.toBoolean())
        assertEquals("{\"a\": 1}", file.readText())
        val second = ok(AssetOps.saveConfigFile, """{"path": "Assets/Data/ops.config.json", "text": "{\"a\": 1}"}""")
        assertFalse(second.getValue("changed").jsonPrimitive.content.toBoolean())
        assertTrue(session.undo())
        assertTrue(session.undo())
        assertFalse(file.exists(), "undo removes the file it created")
    }

    @Test
    fun EngineAsset_CopyMakesTheOverride_ReplaceRestoresTheEngineVersion_UndoRemovesTheCopy() {
        // The template may already carry some engine copies: take a default it has not copied.
        val reference = (EngineDefaults.Materials.ALL + EngineDefaults.Data.ALL)
            .first { EngineDefaultResolver { root }.overrideFile(EngineDefaults.logicalPath(it).orFail()) == null }
        val logical = EngineDefaults.logicalPath(reference).orFail()
        val engineFile = EngineDefaultResolver().engineFile(logical).orFail()

        val out = ok(AssetOps.copyEngineAsset, """{"reference": "$reference"}""")
        val copy = File(ProjectLayout.assetsDir(root), logical)
        assertEquals(copy.relativeTo(root).invariantSeparatorsPath, out.getValue("file").jsonPrimitive.content)
        assertArrayEquals(engineFile.readBytes(), copy.readBytes())
        assertTrue(failed(AssetOps.copyEngineAsset, """{"reference": "$reference"}""").contains("already in the project"))

        copy.writeText("{ \"my\": \"edits\" }")
        val path = copy.relativeTo(root).invariantSeparatorsPath
        val replaced = ok(AssetOps.replaceWithEngine, """{"files": ["$path"]}""")
        assertEquals(path, replaced["replaced"].toString().trim('[', ']', '"'))
        assertArrayEquals(engineFile.readBytes(), copy.readBytes())

        assertTrue(session.undo())
        assertEquals("{ \"my\": \"edits\" }", copy.readText())
        assertTrue(session.undo())
        assertFalse(copy.exists())
        assertNull(EngineDefaultResolver { root }.overrideFile(logical), "back to the engine's file")
    }

    @Test
    fun RelativePath_ShortAndLongSpellingsOfTheRoot_StayInsideTheProject() {
        // GitHub's Windows runner: TEMP is C:\Users\RUNNER~1\..., a canonical lookup returns C:\Users\runneradmin\...
        val short = File(dir, "RUNNER~1/Temp/AssetOps")
        val long = File(dir, "runneradmin/Temp/AssetOps")
        val canonical = { f: File -> File(f.absolutePath.replace("RUNNER~1", "runneradmin")) }

        assertEquals("Assets/Materials/rock.skmat", AssetOps.relativePath(File(long, "Assets/Materials/rock.skmat"), short, canonical))
        assertEquals("Assets/Materials/rock.skmat", AssetOps.relativePath(File(short, "Assets/Materials/rock.skmat"), long, canonical))
        assertEquals("Assets/a.png", AssetOps.relativePath(File(short, "Assets/a.png"), short, canonical), "same spelling: no lookup needed")
        val outside = File(dir, "elsewhere/b.png")
        assertEquals(outside.relativeTo(short).invariantSeparatorsPath, AssetOps.relativePath(outside, short, canonical), "a file outside stays ../")
    }

    @Test
    fun StoreImport_CopiesTheStagedFilesIntoAssets_AndUndoes() {
        val staging = StorePaths.stagingDir(root, "polyhaven", "OpsTable", "gltf-1k")
        File(staging, "a.gltf").apply { parentFile.mkdirs(); writeText("gltf") }
        val stagingPath = staging.relativeTo(root).invariantSeparatorsPath
        val request = """{"request": {"providerId": "polyhaven", "sourceId": "OpsTable", "title": "Ops Table", "license": "cc0",
            "variant": "gltf-1k", "format": "GLTF", "stagingDir": "$stagingPath", "entries": [{"stagedPath": "a.gltf", "targetPath": "a.gltf"}]}}"""

        val folder = File(root, ok(AssetOps.importStoreAsset, request).getValue("folder").jsonPrimitive.content)
        assertTrue(File(folder, "a.gltf").isFile, "imported into $folder")
        assertTrue(session.undo())
        assertFalse(File(folder, "a.gltf").exists())

        val elsewhere = request.replace(stagingPath, "Assets/not-staging")
        assertTrue(failed(AssetOps.importStoreAsset, elsewhere).contains("another project"))
    }

    @Test
    fun AddCity_InstantiatesThePrefabInTheScene_AndUndoes() {
        val prefabFile = root.walkTopDown().first { it.isFile && it.extension == PrefabStore.EXTENSION }
        val prefab = PrefabStore(Serializer()).load(prefabFile)
        val scene = session.scenes.first()
        val before = scene.children.size

        val out = ok(AssetOps.addCity, """{"scene": "${scene.name}", "prefab": "${prefabFile.relativeTo(root).invariantSeparatorsPath}"}""")
        assertEquals(prefab.id, out.getValue("prefab").jsonPrimitive.content)
        val city = scene.children.last()
        assertEquals(prefab.id, city.requireComponent<PrefabInstance>().prefabId)
        assertEquals(before + 1, scene.children.size)

        assertTrue(session.undo())
        assertEquals(before, scene.children.size)
        assertTrue(failed(AssetOps.addCity, """{"scene": "Nope", "prefab": "${prefabFile.relativeTo(root).invariantSeparatorsPath}"}""").contains("not found"))
    }

    @Test
    fun EveryAssetOperation_IsRegistered() {
        assertTrue(EditorOperations.all.containsAll(AssetOps.all))
    }
}
