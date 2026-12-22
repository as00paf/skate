package com.pafoid.skate.engine.render.rhi.vulkan

/** A queue executes in submission order, so a wait that covers serial `n` also covers every serial before it. */
internal class SubmissionTracker {
    var submitted = 0L
        private set
    var completed = 0L
        private set

    /** Recorded commands will land in serial [submitted] + 1. */
    var recording = false

    private val releases = ArrayDeque<Pending>()

    private class Pending(val serial: Long, val action: () -> Unit)

    val pendingReleases: Int get() = releases.size

    fun submit(): Long {
        recording = false
        return ++submitted
    }

    fun complete(serial: Long) {
        if (serial > completed) completed = minOf(serial, submitted)
        drain()
    }

    fun completeAll() = complete(submitted)

    /** Also waits for the commands still being recorded. */
    fun release(action: () -> Unit) {
        val serial = submitted + (if (recording) 1 else 0)
        if (serial <= completed) action() else releases.addLast(Pending(serial, action))
    }

    /** Only after a device wait idle. */
    fun releaseAll() {
        while (releases.isNotEmpty()) releases.removeFirst().action()
    }

    private fun drain() {
        while (releases.isNotEmpty() && releases.first().serial <= completed) releases.removeFirst().action()
    }
}

internal const val DEFAULT_FRAMES_IN_FLIGHT = 2

/** A slot is reused only after its previous frame's fence has signalled. */
internal class FrameRing(
    val framesInFlight: Int,
    private val tracker: SubmissionTracker,
    private val isSignaled: (slot: Int) -> Boolean = { false },
    private val waitFence: (slot: Int) -> Unit,
) {
    init {
        require(framesInFlight >= 1) { "framesInFlight must be at least 1, got $framesInFlight" }
    }

    var slot = 0
        private set

    var frameCount = 0L
        private set

    var isOpen = false
        private set

    /** 0: never submitted, the fence is free. */
    private val fenced = LongArray(framesInFlight)

    fun mustWait(slot: Int): Boolean = fenced[slot] > tracker.completed

    /** Whether the GPU finished submission [serial]; asks the fences, never waits. */
    fun isDone(serial: Long): Boolean {
        if (serial > tracker.completed) {
            for (slot in fenced.indices) if (mustWait(slot) && isSignaled(slot)) tracker.complete(fenced[slot])
        }
        return serial <= tracker.completed
    }

    /** Waits for the oldest frame that covers submission [serial]. */
    fun await(serial: Long) {
        if (isDone(serial)) return
        val slot = fenced.indices.filter { fenced[it] >= serial }.minByOrNull { fenced[it] }
        checkNotNull(slot) { "Submission $serial was never submitted" }
        waitFence(slot)
        tracker.complete(fenced[slot])
    }

    /** Does nothing when a frame is already open. */
    fun begin(): Int {
        if (isOpen) return slot
        if (mustWait(slot)) {
            waitFence(slot)
            tracker.complete(fenced[slot])
        }
        isOpen = true
        return slot
    }

    fun submitFenced(): Long {
        check(isOpen) { "submitFenced outside a frame" }
        val serial = tracker.submit()
        fenced[slot] = serial
        return serial
    }

    fun end() {
        check(isOpen) { "end outside a frame" }
        isOpen = false
        frameCount++
        slot = (slot + 1) % framesInFlight
    }
}
