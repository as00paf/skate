package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.assetimport.osm.CityBuilder
import com.pafoid.skate.editor.assetimport.osm.CityChunk
import com.pafoid.skate.editor.assetimport.osm.CityMaterial
import com.pafoid.skate.editor.assetimport.osm.OsmParser
import com.pafoid.skate.editor.assetimport.osm.OsmSamples
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FeatureShowcaseCityLayersTest {

    private val chunks: List<CityChunk> by lazy {
        val sample = OsmSamples.BARCELONA_MACBA
        val data = OsmParser.parse(EngineDefaultResolver().resolve(sample.reference)!!.readText())
        CityBuilder(data, sample.box, FeatureShowcaseTemplate.CITY_OPTIONS).build()
    }

    /** Above the city's origin. */
    private fun worldHeights(material: CityMaterial): Set<Float> =
        chunks.mapNotNull { it.parts[material] }
            .flatMap { m -> (0 until m.vertexCount).map { m.positions[it * 3 + 1] * FeatureShowcase.CITY_SCALE } }
            .toSet()

    @Test
    fun `the template generates the city at full size with the showcase layer step, 2 cm in the world`() {
        assertEquals(1f, FeatureShowcase.CITY_SCALE)
        assertEquals(FeatureShowcase.CITY_LAYER_STEP.toDouble(), FeatureShowcaseTemplate.CITY_OPTIONS.effectiveLayerStep, 1e-6)
        assertEquals(0.02, FeatureShowcase.CITY_LAYER_STEP.toDouble(), 1e-6)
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

    private fun scene(): Scene {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
            every { it.loadAnimationSync(any()) } returns Animation("idle", emptyList(), 1f, "idle.fbx")
            every { it.getTexture(any()) } returns Texture()
        }
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
        val root = GameObject("City").addComponent(Transform())
        return FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine), FeatureShowcase.City(root, "MACBA", "ODbL"))
    }

    /** World X/Z of every city vertex, as the showcase places the city. */
    private fun worldXz(city: Transform): List<Pair<Float, Float>> = chunks.flatMap { c -> c.parts.values }.flatMap { m ->
        (0 until m.vertexCount).map { city.translation.x + m.positions[it * 3] * city.scale.x to city.translation.z + m.positions[it * 3 + 2] * city.scale.z }
    }

    @Test
    fun `the city stands behind the island, at full size, with its overhanging buildings on the outskirts`() {
        val scene = scene()
        val city = scene.findFirstByName(FeatureShowcase.CITY)!!.getComponent<Transform>()!!
        assertEquals(FeatureShowcase.CITY_SCALE, city.scale.x)
        assertEquals(FeatureShowcase.island().sizeMetres / 2f, FeatureShowcase.ISLAND_HALF_SIZE)
        val islandFar = FeatureShowcase.ISLAND_CENTER.z - FeatureShowcase.ISLAND_HALF_SIZE
        val near = FeatureShowcase.CITY_OUTSKIRTS_NEAR
        assertTrue(near < islandFar && near < FeatureShowcase.FLOOR_FAR_EDGE)
        val points = worldXz(city)
        assertTrue(points.all { it.second < near }, "a city vertex reaches past the outskirts' near edge: ${points.maxOf { it.second }} >= $near")

        val outskirts = scene.findFirstByName(FeatureShowcase.CITY_OUTSKIRTS)!!.getComponent<Transform>()!!
        val minX = outskirts.translation.x - outskirts.scale.x; val maxX = outskirts.translation.x + outskirts.scale.x
        val minZ = outskirts.translation.z - outskirts.scale.z; val maxZ = outskirts.translation.z + outskirts.scale.z
        assertEquals(near, maxZ, 1e-4f, "the outskirts start past the island")
        assertEquals(0f, outskirts.translation.y + outskirts.scale.y, 1e-5f, "the outskirts' top is level with the floor's")
        val ground = chunks.mapNotNull { it.parts[CityMaterial.GROUND] }.flatMap { m -> (0 until m.vertexCount).map { m.positions[it * 3 + 2] } }
        val groundSouth = city.translation.z + ground.max() * city.scale.z
        assertTrue(minZ < groundSouth, "the outskirts run under the city's ground: $minZ vs $groundSouth")
        val beyondGround = points.filter { it.second > groundSouth }
        assertTrue(beyondGround.isNotEmpty(), "the bundled tile has buildings overhanging its south edge")
        assertTrue(beyondGround.all { it.first in minX..maxX }, "an overhanging building stands off the outskirts")
    }

    @Test
    fun `the causeways link the floor's back-right corner to the outskirts around the island, level with the floor`() {
        val scene = scene()
        val island = FeatureShowcase.ISLAND_CENTER
        val half = FeatureShowcase.ISLAND_HALF_SIZE
        fun box(name: String) = scene.findFirstByName(name)!!.getComponent<Transform>()!!.let { t ->
            floatArrayOf(t.translation.x - t.scale.x, t.translation.x + t.scale.x, t.translation.z - t.scale.z, t.translation.z + t.scale.z, t.translation.y + t.scale.y)
        }
        val east = box(FeatureShowcase.CITY_CAUSEWAY_EAST)
        val north = box(FeatureShowcase.CITY_CAUSEWAY_NORTH)
        val outskirts = box(FeatureShowcase.CITY_OUTSKIRTS)
        listOf(east, north, outskirts).forEach { b ->
            assertEquals(0f, b[4], 1e-5f, "level with the floor's top")
            val overlapsIsland = b[0] < island.x + half && b[1] > island.x - half && b[2] < island.z + half && b[3] > island.z - half
            assertTrue(!overlapsIsland, "${b.toList()} overlaps the island")
        }
        assertEquals(FeatureShowcase.FLOOR_RIGHT_EDGE, east[0], 1e-4f, "the east causeway starts at the floor's right edge")
        assertEquals(FeatureShowcase.FLOOR_FAR_EDGE, east[2], 1e-4f, "along the floor's back edge")
        assertEquals(east[2], north[3], 1e-4f, "the north causeway meets the east one")
        assertEquals(outskirts[3], north[2], 1e-4f, "and reaches the outskirts")
        assertTrue(north[0] >= east[0] && north[1] <= east[1])
        assertTrue(north[0] >= outskirts[0] && north[1] <= outskirts[1])
    }

    @Test
    fun `the city's ground stands a layer gap above the outskirts' top, not on it`() {
        val scene = scene()
        val outskirts = scene.findFirstByName(FeatureShowcase.CITY_OUTSKIRTS)!!.getComponent<Transform>()!!
        val top = outskirts.translation.y + outskirts.scale.y // the unit cube spans -1..1
        val city = scene.findFirstByName(FeatureShowcase.CITY)!!.getComponent<Transform>()!!
        val lowest = chunks.flatMap { c -> c.parts.values }.minOf { m -> (0 until m.vertexCount).minOf { m.positions[it * 3 + 1] } }
        assertEquals(FeatureShowcase.CITY_LAYER_GAP, city.translation.y + lowest * FeatureShowcase.CITY_SCALE - top, 1e-4f)
    }
}
