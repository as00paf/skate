package com.pafoid.skate.engine.input

/** Which clock a recorded [InputTimeline] keys its events on. */
enum class TimelineClock {
    /** `frame` keys: replays frame for frame at any `dt` (`scene.*` operations, fixed-step tests). */
    FRAME,

    /**
     * `t` keys (seconds since the start): replays at the recorded times, whatever the frame rate (`project.play`).
     * Stored as 32-bit floats, so frame-exact for takes up to about 30 minutes.
     */
    SECONDS,
}

/**
 * Records resolved action values (what [InputReader.actionValue] returns: bindings, dead zones, contexts and
 * scripted input already applied, never raw keys) once per frame, and turns them into an [InputTimeline] that
 * [InputTimelinePlayer] plays back as the same action stream.
 *
 * Only changes are kept: an action that holds its value writes nothing. In the timeline a change to 1 is a press,
 * a change from 1 to 0 a release, a press that lasts exactly one frame a tap, and anything else a value.
 *
 * The playback matches the recording value for value. Down state and press edges follow from the value (down at
 * |value| >= the reader's press threshold), so an action whose bindings call it down below that threshold (a trigger
 * past its own press point) replays as not down.
 */
class InputActionRecorder {
    private class Change(val frame: Int, val time: Double, val action: String, val value: Float)

    private val changes = ArrayList<Change>()
    private val last = HashMap<String, Float>()

    /** Frames recorded so far: the frame number of the next [record]. */
    var frame: Int = 0
        private set

    /** Seconds recorded so far: the start time of the next [record]. */
    var time: Double = 0.0
        private set

    /** Value changes recorded so far. */
    val changeCount: Int get() = changes.size

    /**
     * Records the frame that starts now and lasts [dt] seconds: [value] of each of [actions], read after the frame's
     * input was sampled. An action missing from [actions] on a later frame keeps its last value; one never recorded
     * starts at 0, as in a fresh playback.
     */
    fun record(dt: Float, actions: Iterable<String>, value: (String) -> Float) {
        for (action in actions) {
            val v = value(action)
            if (v != (last[action] ?: 0f)) {
                changes.add(Change(frame, time, action, v))
                if (v == 0f) last.remove(action) else last[action] = v
            }
        }
        frame++
        time += dt
    }

    /** Records [actions] as [reader] resolves them this frame. */
    fun record(dt: Float, actions: Iterable<String>, reader: InputReader) = record(dt, actions, reader::actionValue)

    /** Forgets everything recorded and starts again at frame 0. */
    fun clear() {
        changes.clear()
        last.clear()
        frame = 0
        time = 0.0
    }

    /**
     * The recording as a timeline keyed on [clock]. Events of the same frame keep the order [record] read the
     * actions in. Actions still held at the end stay held: the playback ends with them down, as the recording did.
     */
    fun toTimeline(clock: TimelineClock = TimelineClock.FRAME): InputTimeline {
        val events = ArrayList<TimelineEvent>(changes.size)
        val previous = HashMap<String, Float>()
        val next = nextOfSameAction()
        val skip = BooleanArray(changes.size)
        changes.forEachIndexed { i, c ->
            if (skip[i]) return@forEachIndexed
            val before = previous[c.action] ?: 0f
            previous[c.action] = c.value
            val release = next[i].takeIf { it >= 0 && isTap(c, before, changes[it]) }
            if (release != null) {
                skip[release] = true
                previous[c.action] = 0f
            }
            val at = when (clock) {
                TimelineClock.FRAME -> TimelineAt.Frame(c.frame)
                TimelineClock.SECONDS -> TimelineAt.Seconds(c.time.toFloat())
            }
            val input = if (release != null) TimelineInput.Tap else inputOf(before, c.value)
            events.add(TimelineEvent(at, c.action, input))
        }
        return InputTimeline(events)
    }

    /** For each change, the index of the next change of the same action, or -1. */
    private fun nextOfSameAction(): IntArray {
        val next = IntArray(changes.size) { -1 }
        val lastIndex = HashMap<String, Int>()
        changes.forEachIndexed { i, c ->
            lastIndex[c.action]?.let { next[it] = i }
            lastIndex[c.action] = i
        }
        return next
    }

    /** A press from 0 to 1 released on the very next frame. */
    private fun isTap(press: Change, before: Float, release: Change): Boolean =
        before == 0f && press.value == 1f && release.value == 0f && release.frame == press.frame + 1

    private fun inputOf(before: Float, value: Float): TimelineInput = when {
        value == 1f && before == 0f -> TimelineInput.Press(true)
        value == 0f && before == 1f -> TimelineInput.Press(false)
        else -> TimelineInput.Value(value)
    }
}

/**
 * Starts and stops an [InputActionRecorder] over [actionMap] and feeds it once per frame: what `InputSystem` records.
 * Separate from the system so the editor's Play recorder and tools share one start/stop contract.
 */
class ActionRecording(private val actionMap: ActionMap) {
    /** The recording [start] started, or null. */
    var recorder: InputActionRecorder? = null
        private set

    /** Actions to read, null for every action [actionMap] defines on each frame (including ones defined later). */
    private var only: List<String>? = null
    private var ids: List<String> = emptyList()
    private var idsRevision = -1

    val isRecording: Boolean get() = recorder != null

    /** Records [actions] (null: every defined action) from the next [frame] on, replacing any recording. */
    fun start(actions: List<String>? = null): InputActionRecorder {
        only = actions
        return InputActionRecorder().also { recorder = it }
    }

    /** Stops and returns the recorder (null when none ran); its [InputActionRecorder.toTimeline] is the take. */
    fun stop(): InputActionRecorder? = recorder.also {
        recorder = null
        only = null
    }

    /** Records this frame's resolved values from [reader]; call after the reader's update. No-op when not recording. */
    fun frame(dt: Float, reader: InputReader) {
        val rec = recorder ?: return
        val actions = only ?: run {
            if (idsRevision != actionMap.revision) {
                ids = actionMap.definitions().map { it.id }
                idsRevision = actionMap.revision
            }
            ids
        }
        rec.record(dt, actions, reader)
    }
}
