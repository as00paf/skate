package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.Scene

/**
 * Rolling buffer of frame records: a time stamp per frame plus each [ReplayTrack]'s data, all preallocated. Frames
 * are numbered from 0 as they are recorded; frame `f` sits in slot `f % capacity`, and the oldest is overwritten when
 * the buffer is full. [firstFrame] until [lastFrame] are the frames playback can use.
 */
class ReplayBuffer(val capacity: Int, val tracks: List<ReplayTrack>, initialEntities: Int = 256) {
    constructor(settings: ReplaySettings, tracks: List<ReplayTrack> = defaultReplayTracks(settings)) :
        this(settings.frames, tracks, settings.entities)

    init {
        require(capacity >= 2) { "a replay buffer needs at least 2 frames, got $capacity" }
    }

    val entities = ReplayEntities(initialEntities)
    private val times = DoubleArray(capacity)

    var firstFrame = 0L
        private set

    /** The frame the next [record] writes. */
    var nextFrame = 0L
        private set

    val lastFrame: Long get() = nextFrame - 1

    val frameCount: Int get() = (nextFrame - firstFrame).toInt()

    val isEmpty: Boolean get() = frameCount <= 0

    init {
        tracks.forEach { it.allocate(capacity, entities) }
    }

    /** Records the state of [scene] at [time] seconds; times must not decrease. */
    fun record(scene: Scene, time: Double) {
        val frame = nextFrame
        if (frame - firstFrame >= capacity) firstFrame = frame - capacity + 1
        times[slot(frame)] = time
        nextFrame = frame + 1
        for (i in tracks.indices) tracks[i].capture(scene, frame)
        for (i in tracks.indices) firstFrame = maxOf(firstFrame, tracks[i].oldestFrame(frame))
        firstFrame = minOf(firstFrame, frame)
    }

    fun timeOf(frame: Long): Double = times[slot(frame)]

    val startTime: Double get() = if (isEmpty) 0.0 else timeOf(firstFrame)

    val endTime: Double get() = if (isEmpty) 0.0 else timeOf(lastFrame)

    /**
     * The recorded frame at or before [time] (clamped to the buffer): binary search over the time stamps. -1 when
     * the buffer is empty.
     */
    fun frameAt(time: Double): Long {
        if (isEmpty) return -1
        var lo = firstFrame
        var hi = lastFrame
        if (time >= timeOf(hi)) lo = hi
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (timeOf(mid) <= time) lo = mid else hi = mid
        }
        return lo
    }

    /** Bytes preallocated by the buffer and its tracks. */
    val memoryBytes: Long
        get() {
            var bytes = times.size.toLong() * Double.SIZE_BYTES + entities.memoryBytes
            for (i in tracks.indices) bytes += tracks[i].memoryBytes
            return bytes
        }

    /** Forgets every frame and entity; keeps the storage. */
    fun clear() {
        firstFrame = 0
        nextFrame = 0
        entities.clear()
        tracks.forEach { it.clear() }
    }

    private fun slot(frame: Long): Int = (frame % capacity).toInt()
}
