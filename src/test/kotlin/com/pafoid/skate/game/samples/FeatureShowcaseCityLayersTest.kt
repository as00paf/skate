package com.pafoid.skate.game.samples

import com.pafoid.skate.editor.assetimport.osm.CityBuilder
import com.pafoid.skate.editor.assetimport.osm.CityChunk
import com.pafoid.skate.editor.assetimport.osm.CityMaterial
import com.pafoid.skate.editor.assetimport.osm.OsmParser
import com.pafoid.skate.editor.assetimport.osm.OsmSamples
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * TLG-50 (EDT-161): the Feature Showcase's city (the bundled MACBA tile, generated with the template's options) keeps
 * its stacked flat layers at least [FeatureShowcase.CITY_LAYER_GAP] apart in the world once scaled by
 * [FeatureShowcase.CITY_SCALE], so roads, paths, plazas, grass and water do not z-fight on the diorama.
 */
class FeatureShowcaseCityLayersTest {

    private val chunks: List<CityChunk> by lazy {
        val sample = OsmSamples.BARCELONA_MACBA
        val data = OsmParser.parse(EngineDefaultResolver().resolve(sample.reference)!!.readText())
        CityBuilder(data, sample.box, FeatureShowcaseTemplate.CITY_OPTIONS).build()
    }

    /** World heights (above the city's origin) of [material]'s render vertices. */
    private fun worldHeights(material: CityMaterial): Set<Float> =
        chunks.mapNotNull { it.parts[material] }
            .flatMap { m -> (0 until m.vertexCount).map { m.positions[it * 3 + 1] * FeatureShowcase.CITY_SCALE } }
            .toSet()

    @Test
    fun `the template generates the city with the showcase layer step, 2 cm in the world at 1 to 40`() {
        assertEquals(FeatureShowcase.CITY_LAYER_STEP.toDouble(), FeatureShowcaseTemplate.CITY_OPTIONS.effectiveLayerStep, 1e-6)
        assertEquals(0.8, FeatureShowcase.CITY_LAYER_STEP.toDouble(), 1e-5)
        assertTrue(FeatureShowcase.CITY_LAYER_GAP >= 0.01f, "at least 1 cm for the overview camera's depth precision")
    }

    @Test
    fun `every stacked flat layer of the showcase city is a layer gap above the one below it, in the world`() {
        val layers = listOf(
            listOf(CityMaterial.GROUND),
            listOf(CityMaterial.GRASS, CityMaterial.WATER, CityMaterial.PLAZA),
            listOf(CityMaterial.PATH),
            listOf(CityMaterial.ROAD),
        )
        val heights = layers.map { materials -> materials.flatMap { worldHeights(it) }.toSet() }
        layers.zip(heights).forEach { (materials, h) ->
            assertTrue(h.isNotEmpty(), "the MACBA tile has $materials")
            assertEquals(1, h.size, "$materials lie flat on one height: $h")
        }
        heights.map { it.single() }.zipWithNext().forEachIndexed { i, (below, above) ->
            assertEquals(FeatureShowcase.CITY_LAYER_GAP, above - below, 1e-4f, "${layers[i + 1]} above ${layers[i]}")
        }
        assertEquals(0f, heights.first().single(), "the ground is the city's base")
    }

    @Test
    fun `the city's ground stands a layer gap above the plinth's top, not on it`() {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
            every { it.loadAnimationSync(any()) } returns Animation("idle", emptyList(), 1f, "idle.fbx")
            every { it.getTexture(any()) } returns Texture()
        }
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
        val root = GameObject("City").addComponent(Transform())
        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine), FeatureShowcase.City(root, "MACBA", "ODbL"))

        val plinth = scene.findFirstByName(FeatureShowcase.CITY_PLINTH)!!.getComponent<Transform>()!!
        val plinthTop = plinth.translation.y + plinth.scale.y // the unit cube spans -1..1
        assertEquals(FeatureShowcase.CITY_PLINTH_HEIGHT, plinthTop, 1e-5f)
        val city = scene.findFirstByName(FeatureShowcase.CITY)!!.getComponent<Transform>()!!
        val lowest = chunks.flatMap { c -> c.parts.values }.minOf { m -> (0 until m.vertexCount).minOf { m.positions[it * 3 + 1] } }
        val ground = city.translation.y + lowest * FeatureShowcase.CITY_SCALE
        assertEquals(FeatureShowcase.CITY_LAYER_GAP, ground - plinthTop, 1e-4f, "the lowest city face is one layer gap above the plinth")
    }
}
