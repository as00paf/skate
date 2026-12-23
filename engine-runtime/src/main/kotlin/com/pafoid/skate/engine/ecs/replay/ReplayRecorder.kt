package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.render.EngineStats
import kotlin.reflect.KClass

/**
 * Records the running scene into [buffer] at [ReplaySettings.recordRate] frames per second, last in the frame (after
 * gameplay, animation and transforms). It records only in Play, not while paused and not in replay mode. Loading a
 * scene starts a new recording. The buffer's size goes to [EngineStats.replayBytes] after every recorded frame.
 */
class ReplayRecorder(
    val settings: ReplaySettings = ReplaySettings(),
    tracks: List<ReplayTrack> = defaultReplayTracks(settings),
) : System() {
    override val phase: SystemPhase get() = SystemPhase.LATE_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(TransformSystem::class)
    override val runsInReplay: Boolean get() = false

    val buffer = ReplayBuffer(settings, tracks)

    private val interval = 1.0 / settings.recordRate
    private var time = 0.0
    private var sinceRecord = Double.MAX_VALUE

    /** Recorded seconds since the scene started playing. */
    val recordedTime: Double get() = time

    /** Seconds the buffer holds now. */
    val keptSeconds: Double get() = buffer.endTime - buffer.startTime

    /**
     * The track whose full storage makes the buffer hold less than [ReplaySettings.seconds]; null while the recording
     * is whole or as long as asked.
     */
    val limitedBy: ReplayTrack?
        get() {
            val whole = buffer.firstFrame == 0L || keptSeconds >= settings.seconds - LENGTH_TOLERANCE_FRAMES * interval
            return if (whole) null else buffer.tracks.maxByOrNull { it.oldestFrame(buffer.lastFrame) }
        }

    override fun init(scene: Scene) {
        super.init(scene)
        buffer.clear()
        time = 0.0
        sinceRecord = Double.MAX_VALUE
        EngineStats.replayBytes.set(buffer.memoryBytes)
    }

    override fun update(dt: Float) {
        time += dt
        sinceRecord += dt
        if (sinceRecord < interval) return
        sinceRecord = if (sinceRecord == Double.MAX_VALUE) 0.0 else (sinceRecord - interval).coerceAtMost(interval)
        buffer.record(scene, time)
        EngineStats.replayBytes.set(buffer.memoryBytes)
    }

    /** A playback of what is recorded so far; assign it to [Scene.replay] to enter replay mode. */
    fun playback(): ReplayPlayback = ReplayPlayback(buffer)

    override fun destroy() {
        super.destroy()
        EngineStats.replayBytes.set(0)
    }
}

private const val LENGTH_TOLERANCE_FRAMES = 2

/** Advances and applies the scene's [Scene.replay] each frame; runs only in replay mode, before transforms. */
class ReplayPlayer : System() {
    override val phase: SystemPhase get() = SystemPhase.UPDATE
    override val runsInReplay: Boolean get() = true

    override fun update(dt: Float) {
        val playback = scene.replay ?: return
        playback.advance(dt)
        playback.apply(scene)
    }
}

/** Adds a [ReplayRecorder] and a [ReplayPlayer] to this manager; returns the recorder. */
fun SystemManager.addReplay(
    settings: ReplaySettings = ReplaySettings(),
    tracks: List<ReplayTrack> = defaultReplayTracks(settings),
): ReplayRecorder {
    val recorder = ReplayRecorder(settings, tracks)
    addSystem(recorder)
    addSystem(ReplayPlayer())
    return recorder
}
