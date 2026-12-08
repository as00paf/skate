package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.FoliagePlacement
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.terrain.TerrainScatterRenderer
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.ScatterPlacer
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** REN-38 (REN-29 task 6): foliage scatter rules on terrain, per resident chunk, and patches standing on terrain. */
class TerrainFoliageTest {
    private val device = FakeRhiDevice()
    private val loader = VAOLoader { device }
    private val scene = Scene("meadow")
    // `also`, not `apply`: inside `apply`, `scene` is the system's own property
    private val transforms = TransformSystem().also { it.init(scene) }
    private val foliage = FoliageSystem().also { it.init(scene) }

    @BeforeEach fun setUp() { RhiContext.device = device }
    @AfterEach fun tearDown() { RhiContext.device = null }

    private val grassRule = ScatterRule(id = "grass", foliageType = FoliageType.DEFAULT_GRASS_ID, densityPer100m2 = 25f, minSpacing = 2f, avoidStamps = false)
    private val rockRule = ScatterRule(id = "rocks", model = "rock.obj", densityPer100m2 = 2f, minSpacing = 4f, avoidStamps = false)

    private val terrain = TerrainComponent(sizeMetres = 64f, sampleSpacing = 1f, chunkQuads = 16).apply {
        applyPreset(TerrainPreset.FLAT)
        biomes.clear()
        biomes.add(Biome(name = "Meadow", scatter = listOf(grassRule, rockRule)))
    }
    private val ground = GameObject("Ground").addComponent(Transform(Vector3f(100f, 3f, 0f))).addComponent(terrain)

    init {
        scene.addChild(ground)
        transforms.update(0f)
        terrain.runtime.ensureBuilt(terrain.key(7L), parallel = false)
    }

    private fun cube(): `3dModel` = `3dModel`(path = "", mesh = listOf(loader.loadToVAO(FloatArray(24), FloatArray(16), FloatArray(24), IntArray(36) { it % 8 })))

    private val renderer = VegetationRenderer(ModelRenderer(mockk(relaxed = true), { device }, loader), { loader })

    @Test
    fun FoliageRules_BecomeOnePatchPerChunk_AtTheTerrainPosition_AndFollowTheResidentChunks() {
        val draws = renderer.collect(scene)
        val chunks = terrain.runtime.chunks.filter { c -> c.scatter.any { it.rule == 0 } }
        assertEquals(chunks.size, draws.size, "one patch per chunk with grass")
        assertTrue(draws.all { it.go === ground && it.layerTypes == listOf(FoliageType.DEFAULT_GRASS_ID, null) })
        val placed = terrain.runtime.chunks.sumOf { c -> c.scatter.count { it.rule == 0 } }
        assertEquals(placed, draws.sumOf { d -> d.cells.single().layers[0].count }, "every grass item, no rock")
        assertTrue(draws.all { d -> d.cells.single().layers[1].count == 0 })
        val cell = draws.first().cells.single()
        assertTrue((0 until cell.layers[0].count).all { cell.layers[0].y(it) == 3f && cell.layers[0].x(it) in 68f..132f }, "terrain at (100, 3, 0): ${(0 until minOf(3, cell.layers[0].count)).map { cell.layers[0].x(it) to cell.layers[0].y(it) }}, h ${terrain.runtime.heightField?.heightAt(0f, 0f)}")

        // Nothing changed: no rebuild
        val builds = renderer.terrainFoliage.builds
        assertSame(cell, renderer.collect(scene).first().cells.single())
        assertEquals(builds, renderer.terrainFoliage.builds)

        // The terrain rebuilt (new chunks, as streaming would bring in): new cells, the old ones dropped
        terrain.runtime.ensureBuilt(terrain.key(8L), parallel = false)
        val again = renderer.collect(scene)
        assertTrue(renderer.terrainFoliage.builds > builds)
        assertTrue(again.none { it.cells.single() === cell })

        // Disabled terrain: no vegetation
        terrain.enabled = false
        assertTrue(renderer.collect(scene).isEmpty())
    }

    @Test
    fun ScatterModels_SkipFoliageRules_EvenWithAModel() {
        val scatter = TerrainScatterRenderer(ModelRenderer(mockk(relaxed = true), { device }, loader), loadModel = { cube() }, device = { device })
        val both = listOf(ScatterPlacer.Entry(grassRule.copy(model = "grass.obj"), 0), ScatterPlacer.Entry(rockRule, 0))
        val chunk = terrain.runtime.chunks.first { c -> c.scatter.any { it.rule == 1 } }
        val batches = scatter.batches(chunk, both, Vector3f())
        assertEquals(listOf("rocks"), batches.map { it.rule.id }, "the grass rule is vegetation, not a scatter model")
    }

    @Test
    fun TerrainPlacement_StandsOnTheTerrainBelow_AndNothingOutsideIt() {
        val patch = FoliageComponent(areaSizeX = 8f, areaSizeZ = 8f, placement = FoliagePlacement.TERRAIN, layers = mutableListOf(FoliageLayer(densityPer100m2 = 50f, minSpacing = 2f)))
        val outside = FoliageComponent(areaSizeX = 8f, areaSizeZ = 8f, placement = FoliagePlacement.TERRAIN)
        scene.addChild(GameObject("Patch").addComponent(Transform(Vector3f(100f, 20f, 0f))).addComponent(patch))
        scene.addChild(GameObject("Far").addComponent(Transform(Vector3f(-500f, 0f, 0f))).addComponent(outside))
        transforms.update(0f)
        foliage.update(0f)
        val ys = patch.runtime.cells.flatMap { c -> (0 until c.layers[0].count).map { c.layers[0].y(it) } }
        assertEquals(16, ys.size, "key ${patch.runtime.key}, layout ${terrain.runtime.layout?.half}, world ${ground.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f())}")
        assertTrue(ys.all { it == 3f }, "on the terrain at y = 3, not at the patch height: $ys")
        assertTrue(outside.runtime.cells.isEmpty())
        assertNull(outside.runtime.pendingKey)
    }
}
