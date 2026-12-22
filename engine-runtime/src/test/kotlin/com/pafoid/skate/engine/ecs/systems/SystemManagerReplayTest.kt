package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayPlayer
import com.pafoid.skate.engine.ecs.replay.ReplayRecorder
import com.pafoid.skate.engine.ecs.replay.ReplaySettings
import com.pafoid.skate.engine.ecs.replay.addReplay
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SystemManagerReplayTest {

    private open class Counting(override val phase: SystemPhase, private val aware: Boolean = false) : System() {
        override val runsWhilePaused get() = aware
        var updates = 0
        var fixed = 0
        var renders = 0
        override fun update(dt: Float) { updates++ }
        override fun fixedUpdate(fixedDt: Float) { fixed++ }
        override fun render(alpha: Float) { renders++ }
    }

    private class Gameplay : Counting(SystemPhase.UPDATE) {
        var mover: GameObject? = null
        override fun update(dt: Float) {
            super.update(dt)
            mover?.getComponent<Transform>()?.translation?.let { it.x += 1f }
        }
    }

    private class Physics : Counting(SystemPhase.FIXED_UPDATE)
    private class Ui : Counting(SystemPhase.LATE_UPDATE, aware = true)
    private class Draw : Counting(SystemPhase.RENDER)

    private val mover = GameObject("Skater").also { go ->
        go.attachComponent(Transform().also { it.init(go) })
    }
    private val scene = Scene("S").apply {
        isRunning = true
        addChild(mover)
    }
    private val gameplay = Gameplay().also { it.mover = mover }
    private val physics = Physics()
    private val ui = Ui()
    private val draw = Draw()
    private val manager = SystemManager()
    private val recorder: ReplayRecorder

    init {
        listOf(gameplay, physics, ui, draw).forEach { manager.addSystem(it) }
        recorder = manager.addReplay(ReplaySettings(seconds = 5f, recordRate = 60f, entities = 16, movingEntities = 4))
        manager.start()
        manager.loadScene(scene)
    }

    private fun frames(n: Int) = repeat(n) { manager.update(1f / 60f); manager.render() }

    private val x: Float
        get() = requireNotNull(mover.getComponent<Transform>()) { "mover has no Transform" }.translation.x

    @Test
    fun ReplayMode_RunsOnlyReplaySystemsEvenWhilePaused_NoFixedSteps() {
        frames(10)
        manager.paused = true
        val counts = listOf(gameplay.updates, physics.fixed, ui.updates, draw.renders)

        scene.replay = recorder.playback()
        frames(5)

        assertTrue(manager.isReplayMode)
        assertEquals(counts[0], gameplay.updates, "gameplay is paused in replay")
        assertEquals(counts[1], physics.fixed, "no fixed steps in replay")
        assertEquals(counts[2] + 5, ui.updates, "UI drives the replay screen")
        assertEquals(counts[3] + 5, draw.renders)
    }

    @Test
    fun ReplayMode_PlaysTheRecordingAndExitRestoresTheLiveState() {
        frames(30)
        val live = x
        manager.paused = true
        val playback = recorder.playback().also { it.playing = false }

        scene.replay = playback
        frames(1)
        assertEquals(1f, x, 1e-4f, "the first recorded frame")
        playback.seek(playback.endTime)
        frames(1)
        assertEquals(live, x, 1e-4f)
        playback.seek((playback.startTime + playback.endTime) / 2)
        frames(1)
        assertTrue(x > 1f && x < live, "mid replay at $x")

        scene.replay = null
        frames(1)
        assertFalse(manager.isReplayMode)
        assertEquals(live, x, "leaving replay returns to the live pose")

        manager.paused = false
        frames(1)
        assertEquals(live + 1f, x, "the game resumes where it was")
    }

    @Test
    fun ReplayMode_PlaybackAdvancesAtItsSpeedAndReverses() {
        frames(60)
        val playback = recorder.playback()
        playback.speed = 2f
        scene.replay = playback
        frames(10)
        assertEquals(playback.startTime + 2 * 10 / 60.0, playback.time, 1e-6)

        playback.reverse = true
        frames(5)
        assertEquals(playback.startTime + 2 * 5 / 60.0, playback.time, 1e-6)
    }

    @Test
    fun ReplayMode_LoadingAnotherSceneLeavesReplayAndRestores() {
        frames(20)
        val live = x
        scene.replay = recorder.playback().also { it.playing = false }
        frames(1)
        assertTrue(x < live)

        manager.loadScene(Scene("Other").apply { isRunning = true })

        assertFalse(manager.isReplayMode)
        assertNull(scene.replay)
        assertEquals(live, x)
    }

    @Test
    fun ReplayRecorder_RecordsOnlyWhilePlayingAndPublishesItsMemory() {
        frames(12)
        assertEquals(12, recorder.buffer.frameCount)
        manager.paused = true
        frames(5)
        assertEquals(12, recorder.buffer.frameCount, "nothing recorded while paused")
        assertEquals(recorder.buffer.memoryBytes, EngineStats.replayBytes.get())
        assertTrue(manager.executionOrder.any { it is ReplayPlayer })
    }
}
