package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraControlSystem
import com.pafoid.skate.engine.ecs.systems.FlyInput
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.streaming.StreamingBudget
import com.pafoid.skate.engine.terrain.streaming.StreamingRings
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor

private const val DT = 1f / 60f
private const val FLIGHT_METRES = 2000f
private const val DRAIN_FRAMES = 300
private const val HOLD_FRAMES = 15 * 60
private const val MB = 1024L * 1024L

class BigIslandStreamingTest {

    private fun scene(): Scene {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        val prefabs = prefabsOver(assets)
            .apply { projectAssetsDir = "P\\Assets\\" }
        return BigIslandTemplate.island(prefabs)
    }

    private fun holdForward(from: Transform? = null): Pair<Vector3f, Float> {
        val scene = scene().apply { isRunning = true }
        fun named(name: String) = scene.children.single { it.name == name }
        val terrain = named(BigIslandTemplate.TERRAIN).requireComponent<TerrainComponent>()
        val camera = named(BigIslandTemplate.CAMERA).requireComponent<Transform>()
        from?.let(camera::copyFrom)
        val eye = camera.translation
        val stream = TerrainStreamingSystem(cameraPosition = { eye }, executor = Executor { it.run() })
        val holdW = CameraControlSystem { FlyInput(forward = 1f) }
        val systems = listOf(TerrainSystem(debounceSeconds = 0f), stream, holdW)
        systems.forEach { it.init(scene) }
        var lowest = Float.MAX_VALUE
        repeat(HOLD_FRAMES) {
            systems.forEach { it.update(DT) }
            lowest = minOf(lowest, eye.y - terrain.runtime.heightField.orFail().heightAt(eye.x, eye.z))
        }
        stream.streamer(terrain)?.close()
        return eye to lowest
    }

    @Test
    fun HoldingForwardFromTheStartView_TheCameraReachesTheGroundAndStaysAboveIt() {
        val (_, lowest) = holdForward()
        assertEquals(2f, lowest, 0.1f, "the flight reaches the ground and stops at the clearance")
    }

    @Test
    fun FlyingDownOverTheSea_TheCameraGoesUnderTheSurfaceAndStopsAboveTheSeabed() {
        val (eye, lowest) = holdForward(Transform(Vector3f(0f, 5f, 1950f), rotation = Vector3f(80f, 180f, 0f)))
        assertTrue(eye.y < BigIslandTemplate.SEA_LEVEL - 1f, "under the sea: $eye")
        assertEquals(2f, lowest, 0.1f, "above the seabed")
    }

    @Test
    fun FlyingAt60MetresPerSecond_StaysWithinTheBudgets_LoadsTheGroundUnderTheWholePath_AndTheSameIslandComesBack() {
        val scene = scene()
        val terrain = scene.children.single { it.name == BigIslandTemplate.TERRAIN }
            .requireComponent<TerrainComponent>()
        val camera = scene.children.single { it.name == BigIslandTemplate.CAMERA }
            .requireComponent<Transform>().translation.let(::Vector3f)
        val build = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        val rings = StreamingRings()
        val stream = TerrainStreamingSystem(cameraPosition = { camera }, executor = Executor { it.run() }, rings = rings).apply { init(scene) }
        val budget = stream.cpuBudgetBytes

        fun frame() {
            build.update(DT)
            stream.update(DT)
        }
        frame()
        val streamer = checkNotNull(stream.streamer(terrain)) { "the island is not streamed" }
        val chunkSize = terrain.runtime.layout.orFail().chunkSize
        val maxResident = StreamingBudget.chunksWithin(rings.detail * rings.unloadFactor, chunkSize)
        val field = { terrain.runtime.heightField.orFail() }

        fun drain(where: String): Int {
            var frames = 0
            while (streamer.queued > 0 || streamer.loading > 0) {
                check(frames++ < DRAIN_FRAMES) { "the queue never drained $where: ${streamer.queued} queued, ${streamer.loading} loading" }
                frame()
            }
            return frames
        }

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
