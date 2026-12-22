package com.pafoid.skate.engine.render.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.ecs.replay.ReplaySettings
import com.pafoid.skate.engine.ecs.replay.addReplay
import com.pafoid.skate.engine.ecs.replay.defaultReplayTracks
import com.pafoid.skate.engine.ecs.systems.ParticleBurstPool
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.render.particles.ParticlePool
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ParticleTrackTest {
    private val scene = Scene("Dust").apply { isRunning = true }
    private val track = ParticleTrack()
    private val manager = SystemManager()
    private val settings = ReplaySettings(seconds = 5f, recordRate = RATE.toFloat(), entities = 16, movingEntities = 4)
    private val recorder = manager.run {
        addSystem(TransformSystem())
        addSystem(ParticleSystem())
        addReplay(settings, defaultReplayTracks(settings) + track)
    }
    private val live = ArrayList<List<Vector3f>>()

    private fun emitter(name: String, configure: ParticleEmitter.() -> Unit = {}): ParticleEmitter {
        val emitter = ParticleEmitter(
            shape = EmissionShape.SPHERE, shapeRadius = 0.5f, emissionRate = 90f,
            lifetimeMin = 0.2f, lifetimeMax = 0.7f,
            speedMin = 1f, speedMax = 4f, endSpeedScale = 0.3f, maxParticles = 40,
        ).apply { gravity.set(0f, -9f, 1f) }.apply(configure)
        scene.addChild(GameObject(name).addComponent(Transform()).addComponent(emitter))
        return emitter
    }

    private fun start() {
        manager.start()
        manager.loadScene(scene)
    }

    private fun play(frames: Int, each: (Int) -> Unit = {}) = repeat(frames) {
        each(it)
        manager.update(1f / RATE)
        live += scene.children.mapNotNull { go -> go.components.firstNotNullOfOrNull { c -> c as? ParticleEmitter } }
            .flatMap { e -> positions(e.runtime.pool) }.sortedBy { p -> p.x }
    }

    private fun positions(pool: ParticlePool) =
        List(pool.count) { Vector3f(pool.posX[it], pool.posY[it], pool.posZ[it]) }

    private fun replayed(): List<Vector3f> = track.emitters.flatMap { positions(it.runtime.pool) }.sortedBy { it.x }

    private fun replay(): ReplayPlayback = recorder.playback().also {
        it.playing = false
        scene.replay = it
    }

    private fun ReplayPlayback.show(frame: Int) {
        seek(buffer.timeOf(frame.toLong()))
        manager.update(0f)
    }

    private fun assertSame(expected: List<Vector3f>, actual: List<Vector3f>, what: String) {
        assertEquals(expected.size, actual.size, "$what: particle count")
        val off = expected.zip(actual).maxOfOrNull { (a, b) -> a.distance(b) } ?: 0f
        assertTrue(off < 2e-3f, "$what: a particle is $off m off")
    }

    @Test
    fun Replay_PutsEveryParticleWhereItWas_InAnyOrder() {
        val mist = emitter("Mist")
        start()
        play(90) { mist.gameObject?.components?.filterIsInstance<Transform>()?.first()?.translation?.x = it * 0.05f }
        val playback = replay()
        for (frame in listOf(60, 10, 89, 0, 35, 34)) {
            playback.show(frame)
            assertSame(live[frame], replayed(), "frame $frame")
        }
        assertTrue(live[60].size > 20)
    }

    @Test
    fun PooledBurst_ReplaysWithItsOwnLook_AfterItsObjectWasReused() {
        val bursts = ParticleBurstPool("Dust", 1)
        start()
        fun burst(size: Float, at: Float) {
            val burst = checkNotNull(bursts.acquire())
            burst.emitter.apply {
                looping = false; duration = 0.05f; emissionRate = 0f; burstCount = 12; maxParticles = 12
                lifetimeMin = 0.3f; lifetimeMax = 0.4f; startSize = size
            }
            bursts.start(scene, burst, "test", Vector3f(at, 0f, 0f))
            burst.emitter.play()
        }
        play(120) {
            bursts.update(scene, 1f / RATE)
            if (it == 10) burst(1f, 5f)
            if (it == 70) burst(2f, -5f)
        }
        assertEquals(0, bursts.liveCount)

        val playback = replay()
        playback.show(20)
        assertSame(live[20], replayed(), "first burst")
        assertEquals(1f, track.emitters.single().startSize)
        playback.show(80)
        assertSame(live[80], replayed(), "second burst")
        assertEquals(2f, track.emitters.single().startSize)
        playback.show(50)
        assertEquals(0, replayed().size, "between the bursts")
    }

    @Test
    fun RestartedClearedAndHiddenEmitters_ShowNoOldParticles() {
        val mist = emitter("Mist")
        start()
        play(100) {
            if (it == 30) mist.play()
            if (it == 60) mist.clear()
            if (it == 80) mist.gameObject?.isVisible = false
        }
        val playback = replay()
        for (frame in listOf(29, 30, 45, 59, 60, 65)) {
            playback.show(frame)
            assertSame(live[frame], replayed(), "frame $frame")
        }
        playback.show(80)
        assertEquals(0, replayed().size, "hidden")
    }

    @Test
    fun LiveParticles_StayFrozen_AndAreDrawnAgainAfterwards() {
        val mist = emitter("Mist")
        start()
        play(60)
        assertNull(ParticleTrack.replayed(scene))
        val before = positions(mist.runtime.pool)
        replay().show(20)
        assertNotNull(ParticleTrack.replayed(scene))
        assertEquals(before, positions(mist.runtime.pool))
        scene.replay = null
        manager.update(0f)
        assertNull(ParticleTrack.replayed(scene))
        assertEquals(before, positions(mist.runtime.pool))
    }

    @Test
    fun FullRing_GivesUpTheOldestFrames() {
        val small = ParticleTrack(spawnsPerFrame = 1)
        val crowded = SystemManager()
        crowded.addSystem(TransformSystem())
        crowded.addSystem(ParticleSystem())
        val recorder = crowded.addReplay(settings, defaultReplayTracks(settings) + small)
        repeat(4) { emitter("Mist$it") }
        crowded.start()
        crowded.loadScene(scene)
        repeat(300) { crowded.update(1f / RATE) }
        val buffer = recorder.buffer
        assertTrue(buffer.firstFrame in 150L..250L, "first playable frame ${buffer.firstFrame}")
        assertEquals(small.oldestFrame(buffer.lastFrame), buffer.firstFrame)
    }

    private companion object {
        const val RATE = 60
    }
}
