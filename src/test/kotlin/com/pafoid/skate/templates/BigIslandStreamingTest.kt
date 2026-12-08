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
import java.util.concurrent.Executor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val DT = 1f / 60f
private const val FLIGHT_METRES = 2000f
/** Frames a single step may need to empty the queue (chunks are built inline, a few per frame). */
private const val DRAIN_FRAMES = 300
private const val MB = 1024L * 1024L

/**
 * TLG-20 (REN-28 task 22): the *Big Island* sample streams within its budgets. The template's scene is flown over in
 * steps of the camera's fast free-fly speed (60 m/s at 60 fps) for 2 km out and back. Chunks are built inline and the
 * queue is drained after each step, so the result is the same on any machine: no wall-clock or frame-time assertion
 * (those are the human's check on the overlay, REN-67). After each step the resident detail chunks fit the CPU budget
 * and the detail ring, and the ground under the camera is detailed; the start's chunks unload 2 km away and the same
 * ground comes back on return.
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
    fun FlyingAt60MetresPerSecond_StaysWithinTheBudgets_LoadsTheGroundUnderTheWholePath_AndTheSameIslandComesBack() {
        val scene = scene()
        val terrain = scene.children.single { it.name == BigIslandTemplate.TERRAIN }.getComponent<TerrainComponent>()!!
        val camera = Vector3f(scene.children.single { it.name == BigIslandTemplate.CAMERA }.getComponent<Transform>()!!.translation)
        val build = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        val rings = StreamingRings()
        // Chunks are built inline, on the frame that dispatches them: the result does not depend on the machine's speed
        val stream = TerrainStreamingSystem(cameraPosition = { camera }, executor = Executor { it.run() }, rings = rings).apply { init(scene) }
        val budget = stream.cpuBudgetBytes

        fun frame() {
            build.update(DT)
            stream.update(DT)
        }
        frame() // first build of the island (overview), not a streaming frame
        val streamer = checkNotNull(stream.streamer(terrain)) { "the island is not streamed" }
        val chunkSize = terrain.runtime.layout!!.chunkSize
        val maxResident = StreamingBudget.chunksWithin(rings.detail * rings.unloadFactor, chunkSize)
        val field = { terrain.runtime.heightField!! }

        /** Runs frames until nothing is queued or loading; returns how many it took. */
        fun drain(where: String): Int {
            var frames = 0
            while (streamer.queued > 0 || streamer.loading > 0) {
                check(frames++ < DRAIN_FRAMES) { "the queue never drained $where: ${streamer.queued} queued, ${streamer.loading} loading" }
                frame()
            }
            return frames
        }

        /** After each step of the flight the queue drains: the budgets hold and the ground under the camera is detailed. */
        fun fly(step: Float, frames: Int, leg: String): Int {
            var worstDrain = 0
            var worstResident = 0
            repeat(frames) { i ->
                camera.z += step
                frame()
                worstDrain = maxOf(worstDrain, drain("$leg, step $i at $camera"))
                worstResident = maxOf(worstResident, streamer.residentCount)
                assertTrue(streamer.residentBytes <= budget, "$leg step $i: ${streamer.residentBytes / MB} MB resident, budget ${budget / MB} MB")
                assertTrue(streamer.residentCount <= maxResident, "$leg step $i: ${streamer.residentCount} chunks resident, ring holds $maxResident")
                assertTrue(field().isDetailed(camera.x, camera.z), "$leg step $i: no detail under the camera at $camera")
            }
            println("TLG-20 Big Island $leg: $frames steps of ${step} m; at most $worstResident of $maxResident chunks resident; " +
                "queue drained within $worstDrain extra frames per step")
            return worstResident
        }

        drain("at the start")
        // Heights along the path before the flight, from the detailed ground near the start
        val start = Vector3f(camera)
        val probes = (0..8).map { Vector3f(start.x - 40f + it * 10f, 0f, start.z - 40f + (it % 3) * 30f) }
        val before = probes.map { field().heightAt(it.x, it.z) }

        val step = BigIslandTemplate.FLY_SPEED_FAST * DT
        val frames = (FLIGHT_METRES / step).toInt()
        fly(-step, frames, "out")
        assertTrue(probes.none { field().isDetailed(it.x, it.z) }, "2 km away, the start's detail chunks are unloaded")
        fly(step, frames, "back")
        assertTrue(camera.distance(start) < 1f, "back at the start: $camera")
        probes.forEachIndexed { i, p ->
            assertTrue(field().isDetailed(p.x, p.z), "detail is back at $p")
            assertEquals(before[i], field().heightAt(p.x, p.z), 1e-3f, "the same ground comes back at $p")
        }
        stream.streamer(terrain)?.close()
    }
}
