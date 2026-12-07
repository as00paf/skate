package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.streaming.StreamingBudget
import com.pafoid.skate.engine.terrain.streaming.StreamingRings
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val DT = 1f / 60f
private const val FLIGHT_METRES = 2000f
private const val SETTLE_FRAMES = 600
private const val MB = 1024L * 1024L

/**
 * TLG-20 (REN-28 task 22): the *Big Island* sample streams within its budgets. The template's scene is flown over at
 * the camera's fast free-fly speed (60 m/s) for 2 km, with chunks built on the real worker pool, the way Play does it.
 * Each frame the resident detail chunks must fit the CPU budget and the detail ring; after the flight the queue drains
 * and the ground under the camera is detailed. The worst main-thread streaming time is logged for the human's
 * frame-time check (GPU upload and drawing are not part of it).
 */
class BigIslandStreamingTest {

    private fun scene(): Scene {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        val prefabs = PrefabsGenerator(mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets })
            .apply { projectAssetsDir = "P\\Assets\\" }
        return BigIslandTemplate.island(prefabs)
    }

    @Test
    fun Sample_IsAStreamedIslandWithAParkOnThePlateau_AndAFastFreeFlyCamera() {
        val scene = scene()
        val terrain = scene.children.single { it.name == BigIslandTemplate.TERRAIN }.getComponent<TerrainComponent>()!!
        assertTrue(terrain.isStreamed(), "the island streams")
        assertEquals(4096f, terrain.effectiveSize())
        val fly = scene.children.single { it.name == BigIslandTemplate.CAMERA }.getComponent<FreeFlyCameraComponent>()!!
        assertEquals(60f, fly.speed * fly.fastMultiplier, "the budgets are measured at the fast speed")
        val park = scene.children.filter { it.name.startsWith("Park_") }
        assertEquals(BigIslandTemplate.PARK.size, park.size)
        terrain.runtime.ensureBuilt(terrain.key(1L), parallel = true)
        val overview = terrain.runtime.awaitOverview()!!
        park.forEach { piece ->
            val p = piece.getComponent<Transform>()!!.translation
            assertEquals(BigIslandTemplate.PLATEAU_HEIGHT, overview.heightAt(p.x, p.z), 0.5f, "ground under ${piece.name}")
            assertTrue(p.y >= BigIslandTemplate.PLATEAU_HEIGHT - 0.01f, "${piece.name} sinks into the plateau: $p")
        }
    }

    @Test
    fun FlyingAt60MetresPerSecond_StaysWithinTheBudgets_AndTheGroundCatchesUp() {
        val scene = scene()
        val terrain = scene.children.single { it.name == BigIslandTemplate.TERRAIN }.getComponent<TerrainComponent>()!!
        val camera = Vector3f(scene.children.single { it.name == BigIslandTemplate.CAMERA }.getComponent<Transform>()!!.translation)
        val build = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        val rings = StreamingRings()
        val stream = TerrainStreamingSystem(cameraPosition = { camera }, rings = rings).apply { init(scene) }
        val budget = stream.cpuBudgetBytes

        fun frame(): Long {
            val start = System.nanoTime()
            build.update(DT)
            stream.update(DT)
            return System.nanoTime() - start
        }
        frame() // first build of the island (overview), not a streaming frame
        val streamer = checkNotNull(stream.streamer(terrain)) { "the island is not streamed" }
        val chunkSize = terrain.runtime.layout!!.chunkSize
        val maxResident = StreamingBudget.chunksWithin(rings.detail * rings.unloadFactor, chunkSize)

        val step = BigIslandTemplate.FLY_SPEED_FAST * DT
        val frames = (FLIGHT_METRES / step).toInt()
        var worstNs = 0L; var worstBytes = 0L; var worstResident = 0; var bare = 0; var bareInFlight = 0
        repeat(frames) { i ->
            camera.z -= step
            val ns = frame()
            if (i > 60) worstNs = maxOf(worstNs, ns) // the first second fills the rings from nothing
            worstBytes = maxOf(worstBytes, streamer.residentBytes)
            worstResident = maxOf(worstResident, streamer.residentCount)
            if (!terrain.runtime.heightField!!.isDetailed(camera.x, camera.z)) { bare++; if (i > 60) bareInFlight++ }
            assertTrue(streamer.residentBytes <= budget, "frame $i: ${streamer.residentBytes / MB} MB resident, budget ${budget / MB} MB")
            assertTrue(streamer.residentCount <= maxResident, "frame $i: ${streamer.residentCount} chunks resident, ring holds $maxResident")
        }
        var settle = 0
        while (settle < SETTLE_FRAMES && (streamer.queued > 0 || streamer.loading > 0 || !terrain.runtime.heightField!!.isDetailed(camera.x, camera.z))) {
            frame(); settle++
            Thread.sleep(1)
        }
        println(
            "TLG-20 Big Island flight: ${frames} frames over ${FLIGHT_METRES.toInt()} m at ${BigIslandTemplate.FLY_SPEED_FAST} m/s; " +
                "worst main-thread streaming ${"%.2f".format(worstNs / 1e6)} ms; peak ${worstBytes / MB} MB of ${budget / MB} MB; " +
                "peak $worstResident of $maxResident chunks; $bare frames without detail under the camera ($bareInFlight after the first second); settled in $settle frames",
        )
        // The far field always draws, so this is coarse ground, never a hole; past the first fill it must stay rare.
        assertTrue(bareInFlight <= frames / 20, "$bareInFlight of $frames frames without detail under the camera")
        assertTrue(settle < SETTLE_FRAMES, "the streamer never caught up: ${streamer.queued} queued, ${streamer.loading} loading")
        assertTrue(terrain.runtime.heightField!!.isDetailed(camera.x, camera.z), "no detail under the camera at $camera")
        stream.streamer(terrain)?.close()
    }
}
