package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.terrain.BiomeSource
import com.pafoid.skate.engine.terrain.StampMode
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TerrainOpsTest {
    private val dir = createTempDirectory("skate-terrain-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("TerrainOps", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val scene get() = session.scenes.first()
    private var count = 0

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun addTerrain(streaming: TerrainStreaming = TerrainStreaming.OFF): Pair<String, TerrainComponent> {
        val terrain = TerrainComponent(sizeMetres = 32f, chunkQuads = 16, recipe = TerrainPreset.FLAT.recipe(), streaming = streaming)
        val name = "Ground${count++}"
        scene.addChild(GameObject(name).addComponent(Transform()).addComponent(terrain))
        return name to terrain
    }

    private fun call(op: Operation<*>, args: String): OpResult = op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): OpResult = call(op, args).also { assertTrue(it is OpResult.Ok, "${op.id} $args: $it") }

    private fun failed(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun target(entity: String) = """"scene":"${scene.name}","entity":"$entity""""

    @Test
    fun AllTerrainOperations_AreRegistered() {
        TerrainOps.all.forEach { assertTrue(EditorOperations.find(it.id) === it, it.id) }
    }

    @Test
    fun ApplyPreset_ChangesTheRecipe_UndoRestores_SamePresetIsANoOp() {
        val (name, terrain) = addTerrain()
        assertTrue(ok(TerrainOps.applyPreset, """{${target(name)},"preset":"rolling_hills"}""").changed)
        assertEquals(TerrainPreset.ROLLING_HILLS.recipe(), terrain.recipe)
        assertFalse(ok(TerrainOps.applyPreset, """{${target(name)},"preset":"ROLLING_HILLS"}""").changed)
        assertTrue(session.undo())
        assertEquals(TerrainPreset.FLAT.recipe(), terrain.recipe)
        assertTrue(failed(TerrainOps.applyPreset, """{${target(name)},"preset":"volcano"}""").contains("ISLAND"))
    }

    @Test
    fun SetStamps_ReadsTheSceneFilesShape_AndSameListIsANoOp() {
        val (name, terrain) = addTerrain()
        val stamps = """{"stamps":[{"x":2,"y":3,"z":-1,"mode":"RAISE_TO"}]}"""
        assertTrue(ok(TerrainOps.setStamps, """{${target(name)},"stamps":$stamps}""").changed)
        assertEquals(listOf(TerrainStamp(x = 2f, y = 3f, z = -1f, mode = StampMode.RAISE_TO)), terrain.stamps)
        assertFalse(ok(TerrainOps.setStamps, """{${target(name)},"stamps":$stamps}""").changed)
        assertTrue(failed(TerrainOps.setStamps, """{${target(name)},"stamps":[{"x":"far"}]}""").startsWith("'stamps' is not valid"))
        assertTrue(session.undo())
        assertTrue(terrain.stamps.isEmpty())
    }

    @Test
    fun CreateAsset_WritesTheSkterrainUnderAssetsData_Once() {
        val (name, terrain) = addTerrain()
        val first = ok(TerrainOps.createAsset, """{${target(name)}}""")
        assertTrue(first.changed)
        val folder = File(projectFile.parentFile, "Assets/Data/$name.skterrain")
        assertTrue(File(folder, "terrain.json").isFile)
        assertEquals(terrain.asset, ((first as OpResult.Ok).data as JsonObject).getValue("asset").jsonPrimitive.content)
        assertEquals(folder.absoluteFile, TerrainOps.createdFolder(first).orFail().absoluteFile)
        assertFalse(ok(TerrainOps.createAsset, """{${target(name)}}""").changed)
    }

    @Test
    fun Stroke_RaisesTheGround_SavesTheAsset_AndIsOneUndoStep() {
        val (name, terrain) = addTerrain()
        val result = ok(TerrainOps.stroke, """{${target(name)},"tool":"raise","points":[[0,0],[1,0],[2,0]],"radius":3,"strength":5,"step":0.5}""")
        assertTrue(result.changed)
        assertTrue(terrain.asset.isNotBlank(), "the asset is created first")
        val field = terrain.runtime.heightField.orFail()
        val raised = field.heightAt(1f, 0f)
        assertTrue(raised > 0.5f, "raised to $raised")
        assertEquals(0f, field.heightAt(14f, 14f), 1e-4f, "outside the brush")
        val regions = File(projectFile.parentFile, "Assets/Data/$name.skterrain/regions")
        assertTrue(regions.listFiles().orEmpty().isNotEmpty(), "the sculpted chunks are saved")

        assertTrue(session.undo())
        assertEquals(0f, terrain.runtime.heightField.orFail().heightAt(1f, 0f), 1e-4f)
        assertTrue(session.redo())
        assertEquals(raised, terrain.runtime.heightField.orFail().heightAt(1f, 0f), 1e-4f)
    }

    @Test
    fun Stroke_Paint_SwitchesToPaintedBiomes_ThenPaints() {
        val (name, terrain) = addTerrain()
        val biome = terrain.biomes.lastIndex
        assertTrue(ok(TerrainOps.stroke, """{${target(name)},"tool":"paint_biome","points":[[0,0]],"radius":4,"biome":$biome}""").changed)
        assertEquals(BiomeSource.PAINTED, terrain.biomeSource)
        val painted = terrain.runtime.chunks.mapNotNull { it.paintedBiomeIds }.flatMap { it.toList() }
        assertTrue(painted.any { it.toInt() == biome }, "biome $biome painted")
        assertTrue(failed(TerrainOps.stroke, """{${target(name)},"tool":"paint_biome","points":[[0,0]],"biome":99}""").startsWith("'biome' must be"))
    }

    @Test
    fun Stroke_RejectsBadInput_AndStreamedTerrains() {
        val (name, _) = addTerrain()
        assertTrue(failed(TerrainOps.stroke, """{${target(name)},"tool":"stamp","points":[[0,0]]}""").startsWith("'tool' must be"))
        assertTrue(failed(TerrainOps.stroke, """{${target(name)},"tool":"raise","points":[[0]]}""").startsWith("Each point"))
        assertTrue(failed(TerrainOps.stroke, """{${target(name)},"tool":"raise","points":[]}""").contains("empty"))
        val (streamed, _) = addTerrain(TerrainStreaming.ON)
        assertTrue(failed(TerrainOps.stroke, """{${target(streamed)},"tool":"raise","points":[[0,0]]}""").contains("streams"))
        assertTrue(failed(TerrainOps.clearTrails, """{${target("Nope")}}""").contains("not found"))
        scene.addChild(GameObject("Plain").addComponent(Transform()))
        assertTrue(failed(TerrainOps.clearTrails, """{${target("Plain")}}""").contains("no TerrainComponent"))
    }

    @Test
    fun Reroll_NextSeedOffset_UndoRestores_ClearTrailsWithoutTrailsIsANoOp() {
        val (name, terrain) = addTerrain()
        val offset = terrain.seedOffset
        assertTrue(ok(TerrainOps.reroll, """{${target(name)}}""").changed)
        assertEquals(offset + 1, terrain.seedOffset)
        assertTrue(session.undo())
        assertEquals(offset, terrain.seedOffset)
        assertFalse(ok(TerrainOps.clearTrails, """{${target(name)}}""").changed)
    }

    @Test
    fun ClearMeshTrails_FromATool_ClearsTheScenesMeshes_AndUndoRestoresThem() {
        val op = EditorOperations.find("scene.clearMeshTrails").orFail()
        val args = """{"scene":"${scene.name}"}"""
        assertFalse(ok(op, args).changed)

        val store = scene.meshTrails.store
        scene.meshTrails.sinkOn(SurfaceTypes.SNOW).orFail().stamp(1f, 2f, 3f, 2f, 0.1f, 1f, TrailStampKind.WHEEL)
        val depth = store.depthAt(2f, 2f)
        assertTrue(depth > 0f)
        assertTrue(ok(op, args).changed)
        assertEquals(0, store.tileCount)
        assertTrue(session.undo())
        assertEquals(depth, store.depthAt(2f, 2f))
        assertTrue(failed(op, """{"scene":"Nope"}""").contains("not found"))
        store.clear()
    }

    @Test
    fun UsePaintedBiomes_FromATool_CreatesTheAsset_AndSwitchesOnce() {
        val (name, terrain) = addTerrain()
        assertTrue(ok(TerrainOps.usePaintedBiomes, """{${target(name)}}""").changed)
        assertEquals(BiomeSource.PAINTED, terrain.biomeSource)
        assertTrue(terrain.asset.isNotBlank())
        assertTrue(terrain.runtime.chunks.all { it.paintedBiomeIds != null })
        assertFalse(ok(TerrainOps.usePaintedBiomes, """{${target(name)}}""").changed)
        assertTrue(session.undo())
        assertNotEquals(BiomeSource.PAINTED, terrain.biomeSource)
    }
}
