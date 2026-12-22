package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.Scene

/**
 * One kind of state a replay records and plays back (transforms, spawns, poses, particles, audio events, the camera).
 * Frames are absolute numbers from [ReplayBuffer]: frame `f` lives in slot `f % frames`, so a track keeps its storage
 * in arrays it allocates once in [allocate] and never allocates while recording. Entities are keyed by GUID through
 * the shared [ReplayEntities] table, so every track agrees on an entity's index.
 */
interface ReplayTrack {
    /** Short name, for stats and logs. */
    val name: String

    /** Bytes this track preallocated. */
    val memoryBytes: Long

    /** Called once before recording: preallocates storage for [frames] frame slots. */
    fun allocate(frames: Int, entities: ReplayEntities)

    /** Writes the state of [scene] for [frame], overwriting whatever the slot held. */
    fun capture(scene: Scene, frame: Long)

    /**
     * The oldest frame this track can still play back after [frame] was captured; earlier data was overwritten. The
     * buffer starts at the newest of every track's answer. The default keeps everything the slots hold.
     */
    fun oldestFrame(frame: Long): Long = Long.MIN_VALUE

    /**
     * Puts [scene] in the state between frames [a] and [b] (`a <= b`, both recorded), [alpha] in [0, 1] from [a] to
     * [b]. Called only in replay mode, between [enterReplay] and [exitReplay].
     */
    fun apply(scene: Scene, a: Long, b: Long, alpha: Float)

    /** Saves the live state [apply] will change, before the first [apply]. */
    fun enterReplay(scene: Scene) {}

    /** Restores the state [enterReplay] saved, so the game resumes exactly where replay mode began. */
    fun exitReplay(scene: Scene) {}

    /** Forgets every recorded frame (a new scene or a new run); keeps the allocated storage. */
    fun clear()
}

/** The tracks the ECS core provides: spawns and despawns first, so [TransformTrack] writes to the right objects. */
fun defaultReplayTracks(settings: ReplaySettings = ReplaySettings()): List<ReplayTrack> =
    listOf(LifecycleTrack(settings.lifecycleEvents), TransformTrack(settings))
