package com.pafoid.skate.engine.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/** [InputActionRecorder]: device input recorded as actions replays through [InputTimelinePlayer] as the same stream. */
class InputActionRecorderTest {

    private class Devices : RawInput {
        val keys = mutableSetOf<Int>()
        val axes = HashMap<Int, Float>()
        override fun isKeyDown(key: Int) = key in keys
        override fun wasKeyPressed(key: Int) = key in keys
        override fun isMouseButtonDown(button: Int) = false
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 0f
        override fun mouseDeltaY() = 0f
        override fun scrollY() = 0f
        override fun isGamepadConnected(pad: Int) = true
        override fun gamepadAxis(axis: Int, pad: Int) = axes[axis] ?: 0f
        override fun isGamepadButtonDown(button: Int, pad: Int) = false
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = false
    }

    private val actions = listOf("Jump", "Steer", "Pause")

    private fun map() = ActionMap()
        .define(button("Jump", Keys.SPACE))
        .define(
            ActionDefinition(
                "Steer", InputContext.GAMEPLAY, "Test", kind = ActionKind.AXIS,
                defaults = listOf(ActionBinding.Key(Keys.A, -1f), ActionBinding.GamepadAxis(0)),
            )
        )
        .define(button("Pause", Keys.ESCAPE))

    private fun button(id: String, key: Int) =
        ActionDefinition(id, InputContext.GAMEPLAY, "Test", defaults = listOf(ActionBinding.Key(key)))

    /** Per frame: (action, value, down, pressed) for each action. */
    private data class Sample(val action: String, val value: Float, val down: Boolean, val pressed: Boolean)

    private fun InputReader.sample(): List<Sample> =
        actions.map { Sample(it, actionValue(it), isActionDown(it), wasActionPressed(it)) }

    /** What the player presses on each frame: keys and the left stick's x. */
    private fun drive(raw: Devices, frame: Int) {
        raw.keys.clear()
        raw.axes.clear()
        if (frame in 2..5) raw.keys.add(Keys.SPACE) // a held press
        if (frame == 8) raw.keys.add(Keys.SPACE) // a one-frame press: a tap
        if (frame in 10..13) raw.axes[0] = 0.2f + frame * 0.05f // an analog ramp
        if (frame in 14..15) raw.keys.add(Keys.A) // -1 while a key steers
        if (frame == 17 || frame == 19) raw.keys.add(Keys.ESCAPE) // two taps a frame apart
        if (frame >= 21) raw.keys.add(Keys.SPACE) // still held when the recording ends
    }

    private fun recordSession(dts: List<Float>): Pair<InputActionRecorder, List<List<Sample>>> {
        val raw = Devices()
        val reader = ActionInputReader(raw, map())
        val recorder = InputActionRecorder()
        val stream = dts.mapIndexed { frame, dt ->
            drive(raw, frame)
            reader.update()
            recorder.record(dt, actions, reader)
            reader.sample()
        }
        return recorder to stream
    }

    private fun replay(timeline: InputTimeline, dts: List<Float>): List<List<Sample>> {
        val scripted = ScriptedActions()
        val reader = ActionInputReader(Devices(), map(), scripted = scripted)
        val player = InputTimelinePlayer(timeline, scripted)
        return dts.map { dt ->
            player.step(dt)
            reader.update()
            reader.sample()
        }
    }

    @Test
    fun Recorder_FrameTimelineReplaysTheSameActionStream() {
        val dts = List(24) { 1f / 60f }
        val (recorder, recorded) = recordSession(dts)
        val text = recorder.toTimeline(TimelineClock.FRAME).toJsonl()

        assertEquals(recorded, replay(InputTimeline.parse(text), dts))
        // Frame keys do not depend on dt: the same take replays frame for frame at another rate.
        assertEquals(recorded, replay(InputTimeline.parse(text), List(24) { 1f / 30f }))
    }

    @Test
    fun Recorder_SecondsTimelineReplaysTheSameActionStreamAtTheRecordedFrameTimes() {
        val dts = List(24) { i -> if (i % 3 == 0) 1f / 30f else 1f / 144f } // an uneven frame rate
        val (recorder, recorded) = recordSession(dts)
        val text = recorder.toTimeline(TimelineClock.SECONDS).toJsonl()

        assertEquals(recorded, replay(InputTimeline.parse(text), dts))
    }

    @Test
    fun Recorder_WritesPressesTapsAndValuesOnlyOnChanges() {
        val (recorder, _) = recordSession(List(24) { 1f / 60f })
        val timeline = recorder.toTimeline()
        val jump = timeline.inputsOf("Jump")
        assertEquals(
            listOf(
                2 to TimelineInput.Press(true), 6 to TimelineInput.Press(false),
                8 to TimelineInput.Tap,
                21 to TimelineInput.Press(true),
            ),
            jump,
        )
        val pause = timeline.inputsOf("Pause")
        assertEquals(listOf(17 to TimelineInput.Tap, 19 to TimelineInput.Tap), pause)
        val steer = timeline.events.filter { it.action == "Steer" }.map { it.input }
        assertEquals(6, steer.size, "4 ramp values, -1 for the key, then 0 when it is let go")
        assertEquals(TimelineInput.Value(-1f), steer[4])
        assertEquals(TimelineInput.Value(0f), steer.last())
        assertEquals(24, recorder.frame)
    }

    private fun InputTimeline.inputsOf(action: String): List<Pair<Int, TimelineInput>> =
        events.filter { it.action == action }.map { (it.at as TimelineAt.Frame).frame to it.input }

    @Test
    fun Recording_ReadsTheChosenActionsOrEveryDefinedOneWhileStarted() {
        val raw = Devices()
        val actionMap = map()
        val reader = ActionInputReader(raw, actionMap)
        val recording = ActionRecording(actionMap)
        raw.keys.addAll(listOf(Keys.SPACE, Keys.ESCAPE))
        recording.frame(1f / 60f, reader) // not recording: nothing happens
        assertEquals(null, recording.stop())

        recording.start(listOf("Jump"))
        recording.frame(1f / 60f, reader)
        assertEquals(listOf("Jump"), recording.stop()!!.toTimeline().events.map { it.action })

        recording.start()
        actionMap.define(button("Late", Keys.ESCAPE)) // defined after the start: still recorded
        recording.frame(1f / 60f, reader)
        assertEquals(listOf("Jump", "Pause", "Late"), recording.stop()!!.toTimeline().events.map { it.action })
        assertFalse(recording.isRecording)
    }

    @Test
    fun Recorder_ClearStartsOver() {
        val (recorder, _) = recordSession(List(10) { 1f / 60f })
        recorder.clear()
        assertEquals(0, recorder.frame)
        assertEquals(0.0, recorder.time)
        assertEquals(emptyList<TimelineEvent>(), recorder.toTimeline().events)
    }

    @Test
    fun Timeline_JsonlRoundTripsEveryEventKind() {
        val timeline = InputTimeline(
            listOf(
                TimelineEvent(TimelineAt.Frame(0), "Steer", TimelineInput.Value(-0.125f)),
                TimelineEvent(TimelineAt.Seconds(1.0E-5f), "Jump", TimelineInput.Press(true)),
                TimelineEvent(TimelineAt.Seconds(2.5f), "Jump", TimelineInput.Press(false)),
                TimelineEvent(TimelineAt.Frame(60), "say \"hi\"", TimelineInput.Tap),
            )
        )
        assertEquals(timeline, InputTimeline.parse(timeline.toJsonl()))
        assertEquals("", InputTimeline(emptyList()).toJsonl())
    }
}
