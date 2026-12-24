package com.pafoid.skate.engine.input

import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class InputTimelineTest {

    private fun error(text: String): String =
        assertThrows<InputTimelineException> { InputTimeline.parse(text) }.message.orFail()

    @Test
    fun InputTimeline_ParsesTheDesignNoteJsonl() {
        val timeline = InputTimeline.parse(
            """
            {"frame": 0,   "action": "Steer", "value": -0.5}
            {"frame": 60,  "action": "Jump",  "press": true}

            {"frame": 64,  "action": "Jump",  "press": false}
            {"t": 2.5,     "action": "Pause", "tap": true}
            """.trimIndent()
        )
        assertEquals(
            listOf(
                TimelineEvent(TimelineAt.Frame(0), "Steer", TimelineInput.Value(-0.5f)),
                TimelineEvent(TimelineAt.Frame(60), "Jump", TimelineInput.Press(true)),
                TimelineEvent(TimelineAt.Frame(64), "Jump", TimelineInput.Press(false)),
                TimelineEvent(TimelineAt.Seconds(2.5f), "Pause", TimelineInput.Tap),
            ),
            timeline.events,
        )
    }

    @Test
    fun InputTimeline_ParsesAnInlineJsonArray() {
        val timeline = InputTimeline.parse("""  [{"t": 0, "action": "Jump", "tap": true}, {"frame": 3, "action": "Jump", "value": 1}]""")
        assertEquals(
            listOf(
                TimelineEvent(TimelineAt.Seconds(0f), "Jump", TimelineInput.Tap),
                TimelineEvent(TimelineAt.Frame(3), "Jump", TimelineInput.Value(1f)),
            ),
            timeline.events,
        )
    }

    @Test
    fun InputTimeline_EmptyTextAndByteOrderMark() {
        assertEquals(emptyList<TimelineEvent>(), InputTimeline.parse("\n  \n").events)
        assertEquals(emptyList<TimelineEvent>(), InputTimeline.parse("[]").events)
        assertEquals(1, InputTimeline.parse("\uFEFF{\"frame\": 1, \"action\": \"A\", \"tap\": true}\r\n").events.size)
    }

    @Test
    fun InputTimeline_ErrorsNameTheLineOrEvent() {
        assertTrue(error("{\"frame\":0,\"action\":\"A\",\"tap\":true}\n\n{oops").startsWith("line 3: not valid JSON"))
        assertTrue(error("""[{"frame":0,"action":"A","tap":true}, {"frame":0,"action":"A"}]""").startsWith("event 2:"))
        assertTrue(error("""{"frame":0}""").contains("'action'"))
    }

    @Test
    fun InputTimeline_RejectsBadTiming() {
        assertTrue(error("""{"action":"A","tap":true}""").contains("missing 'frame' or 't'"))
        assertTrue(error("""{"frame":1,"t":1,"action":"A","tap":true}""").contains("not both"))
        assertTrue(error("""{"frame":-1,"action":"A","tap":true}""").contains("integer >= 0"))
        assertTrue(error("""{"frame":1.5,"action":"A","tap":true}""").contains("integer >= 0"))
        assertTrue(error("""{"frame":"1","action":"A","tap":true}""").contains("integer >= 0"))
        assertTrue(error("""{"t":-0.5,"action":"A","tap":true}""").contains("'t' must be a number >= 0"))
    }

    @Test
    fun InputTimeline_RejectsBadInputs() {
        assertTrue(error("""{"frame":0,"action":"A"}""").contains("exactly one of"))
        assertTrue(error("""{"frame":0,"action":"A","tap":true,"press":true}""").contains("exactly one of"))
        assertTrue(error("""{"frame":0,"action":"A","tap":false}""").contains("'tap' must be true"))
        assertTrue(error("""{"frame":0,"action":"A","press":"yes"}""").contains("'press' must be true or false"))
        assertTrue(error("""{"frame":0,"action":"A","value":"1"}""").contains("'value' must be a number"))
        assertTrue(error("""{"frame":0,"action":"","tap":true}""").contains("'action'"))
        assertTrue(error("""{"frame":0,"action":"A","tap":true,"fram":1}""").contains("unknown key 'fram'"))
        assertTrue(error("""[1]""").contains("event 1: an event must be a JSON object"))
        assertTrue(error("""{"frame":0,"action":["A"],"tap":true}""").contains("'action'"))
    }

    @Test
    fun InputTimeline_TextEventsHaveNoAction_AndReadBackEqual() {
        val timeline = InputTimeline.parse("""{"t":1.5,"text":"say \"hi\" é"}""")
        assertEquals(timeline, InputTimeline.parse(timeline.toJsonl()))
        assertEquals(emptyList<String>(), timeline.unknownActions(ActionMap()))
        assertTrue(error("""{"frame":0,"text":""}""").contains("'text' must be"))
        assertTrue(error("""{"frame":0,"text":5}""").contains("'text' must be"))
        assertTrue(error("""{"frame":0,"text":"a","action":"A"}""").contains("takes no 'action'"))
        assertTrue(error("""{"frame":0,"text":"a","player":1}""").contains("takes no 'player'"))
        assertTrue(error("""{"frame":0,"text":"a","tap":true}""").contains("exactly one of"))
    }

    @Test
    fun InputTimeline_UnknownActionsAreTheIdsTheMapDoesNotDefine() {
        val map = ActionMap().define(ActionDefinition("Jump", InputContext.GAMEPLAY, "Test"))
        val timeline = InputTimeline.parse(
            """
            {"frame":0,"action":"Steer","value":1}
            {"frame":0,"action":"Jump","tap":true}
            {"frame":1,"action":"Steer","value":0}
            {"frame":1,"action":"Pause","tap":true}
            """.trimIndent()
        )
        assertEquals(listOf("Steer", "Pause"), timeline.unknownActions(map))
    }

    @Test
    fun InputTimeline_RawCodesReadBackAsWritten() {
        val timeline = InputTimeline.parse(
            """
            {"frame": 1, "code": "key.t", "tap": true}
            {"frame": 2, "code": "axis.left_x.neg", "value": 0.5}
            {"frame": 3, "code": "pad.a", "press": true, "player": 2}
            """.trimIndent(),
        )
        val sources = listOf(
            ActionBinding.Key('T'.code), ActionBinding.GamepadAxis(0, -1f), ActionBinding.GamepadButton(0),
        )
        assertEquals(sources, timeline.events.map { it.source })
        assertEquals(3, timeline.pads)
        assertEquals(emptyList<String>(), timeline.unknownActions(ActionMap()))
        assertEquals(timeline, InputTimeline.parse(timeline.toJsonl()))
    }

    @Test
    fun InputTimeline_RejectsBadRawEvents() {
        assertTrue(error("""{"frame":0,"code":"key.nope","tap":true}""").startsWith("line 1: unknown code 'key.nope'"))
        assertTrue(error("""{"frame":0,"code":5,"tap":true}""").contains("'code' must be a string"))
        assertTrue(error("""{"frame":0,"code":"key.t","action":"A","tap":true}""").contains("not both"))
        assertTrue(error("""{"frame":0,"code":"key.t","text":"a"}""").contains("takes no 'code'"))
        assertTrue(error("""{"frame":0,"code":"key.t","value":1}""").contains("'key.t' takes 'press' or 'tap'"))
        assertTrue(error("""{"frame":0,"code":"axis.lt","value":-0.5}""").contains("from 0 to 1"))
        assertTrue(error("""{"frame":0,"code":"mouse.left","tap":true,"player":0}""").contains("takes no 'player'"))
    }
}
