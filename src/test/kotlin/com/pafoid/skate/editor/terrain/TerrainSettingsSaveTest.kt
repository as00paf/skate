package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.terrain.TerrainAssetStore
import com.pafoid.skate.engine.assets.terrain.TerrainDocument
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.terrain.BiomeSource
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.ScatterRule
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * EDT-96: biome, layer-rule, scatter-rule, layer and climate edits made in the inspector reach the terrain asset when the
 * scene is saved, so the asset applied on reopen carries them; unchanged and unlinked terrains are not rewritten.
 */
class TerrainSettingsSaveTest {
    private val dir: File = kotlin.io.path.createTempDirectory("skate-terrain-settings").toFile()
    private val stores = HashMap<String, TerrainAssetStore>()
    private var saves = 0
    private val saver = TerrainSettingsSave(
        stored = { ref -> stores[ref]?.loadDocument() },
        save = { saves++; stores.getValue(it.asset).save(it) },
    )

    @AfterEach
    fun cleanup() {
        dir.deleteRecursively()
    }

    /** On its object before the asset is created, as in the editor: the stored seed name follows the object's name. */
    private fun linkedTerrain(name: String): TerrainComponent {
        val terrain = TerrainComponent()
        GameObject(name).addComponent(terrain)
        val folder = TerrainAssetStore.create(dir, name, terrain)
        stores[terrain.asset] = TerrainAssetStore(folder)
        return terrain
    }

    @Test
    fun EditedSettings_AreSavedInTheAsset_AndAppliedOnReopen() {
        val terrain = linkedTerrain("Island")
        val scene = Scene("S").also { it.addChild(terrain.gameObject!!) }

        terrain.layers.add(TerrainLayer(material = "mud.skmat", tilingMetres = 2f, triplanar = true))
        val biome = terrain.biomes[0]
        terrain.biomes[0] = biome.copy(
            name = "Marsh",
            debugColor = listOf(0.2f, 0.4f, 0.1f),
            layerRules = biome.layerRules + LayerRule(layer = terrain.layers.lastIndex, weight = 0.5f, maxSlope = 20f),
            scatter = biome.scatter + ScatterRule(id = "scatter-00beef", foliageType = "engine:foliage/grass", densityPer100m2 = 40f),
        )
        terrain.biomeSource = BiomeSource.PAINTED
        terrain.climate = terrain.climate.copy(lapseRate = 0.05f, borderSharpness = 9f)

        assertEquals(listOf(terrain), saver.saveChanged(scene))

        val stored = stores.getValue(terrain.asset).loadDocument()
        assertEquals(TerrainDocument.of(terrain), stored)
        val reopened = TerrainComponent().also { stored.applyTo(it) }
        assertEquals("Marsh", reopened.biomes[0].name)
        assertEquals(terrain.biomes, reopened.biomes)
        assertEquals(terrain.layers, reopened.layers)
        assertEquals(terrain.climate, reopened.climate)
        assertEquals(BiomeSource.PAINTED, reopened.biomeSource)
    }

    @Test
    fun UnchangedOrUnlinkedTerrains_AreNotSaved() {
        val linked = linkedTerrain("Hills")
        val unlinked = TerrainComponent()
        val scene = Scene("S").also {
            it.addChild(linked.gameObject!!)
            it.addChild(GameObject("B").also { g -> g.addComponent(unlinked) })
        }
        unlinked.climate = unlinked.climate.copy(lapseRate = 0.07f)

        assertEquals(emptyList<TerrainComponent>(), saver.saveChanged(scene))
        assertEquals(0, saves)
    }

    @Test
    fun TerrainsOnNestedObjects_AreFound() {
        val nested = linkedTerrain("Nested")
        val scene = Scene("S").also {
            it.addChild(GameObject("Parent").also { p -> p.addChild(nested.gameObject!!) })
        }
        nested.climate = nested.climate.copy(gridSize = 2, grid = listOf(0, 1, 1, 0))

        assertEquals(listOf(nested), TerrainSettingsSave.terrainsIn(scene))
        saver.saveChanged(scene)
        assertEquals(1, saves)
        assertTrue(saver.saveChanged(scene).isEmpty(), "saved once: nothing left to save")
    }
}
