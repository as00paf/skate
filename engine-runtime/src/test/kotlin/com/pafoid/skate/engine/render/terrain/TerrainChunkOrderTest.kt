package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.terrain.TerrainChunkBuilder
import com.pafoid.skate.engine.terrain.TerrainPreset
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** [TerrainRenderer.sync] returns resident chunks by `cz * chunksPerSide + cx`, whatever the upload order. */
class TerrainChunkOrderTest {
    private val device = FakeRhiDevice()

    @BeforeEach fun setUp() { RhiContext.device = device }

    @AfterEach fun tearDown() { RhiContext.device = null }

    private fun streamedTerrain(): Pair<Scene, TerrainComponent> {
        val t = TerrainComponent(sizeMetres = 512f, chunkQuads = 32, recipe = TerrainPreset.ROLLING_HILLS.recipe(),
            streaming = TerrainStreaming.ON, biomes = mutableListOf())
        val scene = Scene("S").also { it.addChild(GameObject("World").addComponent(Transform()).addComponent(t)) }
        TerrainSystem(debounceSeconds = 0f).apply { init(scene) }.update(0f)
        t.runtime.awaitOverview()
        return scene to t
    }

    private fun indices(chunks: Collection<TerrainRenderer.GpuChunk>, perSide: Int) =
        chunks.map { it.data.cz * perSide + it.data.cx }

    @Test
    fun Sync_ReturnsChunksInGridOrder_ThroughUploadsEvictionsAndReplacements() {
        val (scene, t) = streamedTerrain()
        val g = t.runtime.generator!!
        val perSide = t.runtime.layout!!.chunksPerSide
        val cells = (0 until 4).flatMap { cz -> (0 until 5).map { cx -> cx to cz } }.shuffled(Random(7))
        for ((cx, cz) in cells) t.runtime.putChunk(TerrainChunkBuilder.build(g, cx, cz))
        val renderer = TerrainRenderer(device = { device })
        renderer.setUploadBudget(Long.MAX_VALUE, Long.MAX_VALUE)
        val d = ArrayList<TerrainRenderer.Draw>().also { renderer.collect(scene, it) }.single()
        renderer.sync(d); renderer.drainUploads()
        val all = indices(renderer.sync(d), perSide)
        assertEquals(cells.map { (cx, cz) -> cz * perSide + cx }.sorted(), all)

        // Evict two, replace one with a new object: still sorted, and the replacement takes its place
        t.runtime.removeChunk(2, 1); t.runtime.removeChunk(0, 3)
        val replacement = TerrainChunkBuilder.build(g, 4, 0)
        t.runtime.putChunk(replacement)
        renderer.sync(d); renderer.drainUploads()
        val after = renderer.sync(d)
        assertEquals(all - (1 * perSide + 2) - (3 * perSide + 0), indices(after, perSide))
        assertSame(replacement, after.single { it.data.cx == 4 && it.data.cz == 0 }.data)
        renderer.destroy()
    }

    @Test
    fun TwoRenderers_UploadingInDifferentOrders_ReturnTheSameSequence() {
        val sequences = listOf(1, 2).map { seed ->
            val (scene, t) = streamedTerrain()
            val g = t.runtime.generator!!
            val cells = (0 until 9).map { it % 3 to it / 3 }.shuffled(Random(seed))
            for ((cx, cz) in cells) t.runtime.putChunk(TerrainChunkBuilder.build(g, cx, cz))
            val renderer = TerrainRenderer(device = { device })
            renderer.setUploadBudget(Long.MAX_VALUE, Long.MAX_VALUE)
            val d = ArrayList<TerrainRenderer.Draw>().also { renderer.collect(scene, it) }.single()
            renderer.sync(d); renderer.drainUploads()
            renderer.sync(d).map { it.data.cx to it.data.cz }.also { renderer.destroy() }
        }
        assertEquals(sequences[0], sequences[1])
    }
}
