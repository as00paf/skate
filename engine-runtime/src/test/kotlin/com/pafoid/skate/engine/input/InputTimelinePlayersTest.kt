package com.pafoid.skate.engine.input

import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class InputTimelinePlayersTest {
    private val text = """
        {"frame": 0, "player": 1, "action": "Steer", "value": -1}
        {"frame": 0, "action": "Steer", "value": 0.5}
        {"frame": 1, "player": 0, "action": "Jump", "tap": true}
    """.trimIndent()

    @Test
    fun InputTimeline_PlayerKeyParsesAndRoundTrips() {
        val timeline = InputTimeline.parse(text)
        assertEquals(listOf(1, -1, 0), timeline.events.map { it.player })
        assertEquals(timeline, InputTimeline.parse(timeline.toJsonl()))
        val singleLine = timeline.toJsonl().lines()[1]
        assertTrue(singleLine.startsWith("{\"frame\": 0, \"action\""), "no key for the single player: $singleLine")
    }

    @Test
    fun InputTimeline_PlayerMustBeAnIntegerInRange() {
        listOf("-1", "4", "\"1\"", "0.5").forEach { p ->
            val line = """{"frame":0,"player":$p,"action":"a","tap":true}"""
            val e = assertThrows<InputTimelineException> { InputTimeline.parse(line) }
            assertTrue(e.message.orFail().contains("'player'"), e.message)
        }
    }

    @Test
    fun InputTimelinePlayer_EventsGoToTheirPlayersScriptedActions() {
        val single = ScriptedActions()
        val players = List(2) { ScriptedActions() }
        val player = InputTimelinePlayer(InputTimeline.parse(text), single) { players.getOrNull(it) }
        player.step(1f / 60f)
        assertEquals(0.5f, single.value("Steer"))
        assertEquals(-1f, players[1].value("Steer"))
        assertEquals(0f, players[0].value("Steer"))
        player.step(1f / 60f)
        assertEquals(1f, players[0].value("Jump"))
        assertEquals(0f, single.value("Jump"))
        player.step(1f / 60f)
        assertEquals(0f, players[0].value("Jump"), "a player's tap lasts one frame")
    }

    @Test
    fun InputTimelinePlayer_WithoutPlayerTargetsPlayerEventsAreDropped() {
        val single = ScriptedActions()
        InputTimelinePlayer(InputTimeline.parse(text), single).step(1f / 60f)
        assertEquals(mapOf("Steer" to 0.5f), single.held)
    }
}
