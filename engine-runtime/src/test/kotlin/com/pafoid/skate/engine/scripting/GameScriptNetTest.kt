package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.runtime.GameScriptNet
import com.pafoid.skate.engine.scripting.runtime.NoFacadeEnv
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.ReplicatedFields
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** `ctx.net` without a session (tools, tests), and the replicated-field registry. The online paths: ScriptNetTest. */
class GameScriptNetTest {
    private val warnings = ArrayList<String>()
    private val delivered = ArrayList<() -> Unit>()
    private val net = GameScriptNet({ null }, NoOpScriptInput, NoFacadeEnv, { delivered += it }, { warnings += it })

    @Test
    fun WithoutASession_TheGameIsItsOwnOfflineHost_AndOnlineCallsAreRefused() {
        assertEquals("offline", net.status)
        assertTrue(net.isHost)
        assertFalse(net.isOnline)
        assertEquals(listOf(0), net.players.map { it.id })
        assertSame(NoOpScriptInput, net.input(0), "the local player's input is ctx.input")
        assertNull(net.input(1))
        assertFalse(net.host())
        assertFalse(net.send("hello", 1))
        assertNull(net.spawn("car"))
        assertTrue(warnings.all { "no online session" in it } && warnings.size == 3, warnings.toString())
    }

    @Test
    fun FindGames_WithoutASession_AnswersAnEmptyListThroughTheScriptsCallbacks() {
        var games: Int? = null
        net.findGames { games = it.size }
        assertNull(games, "answers go through the script's callback guard")
        delivered.single()()
        assertEquals(0, games)
    }

    @Test
    fun EngineNames_AndBadValues_AreRefusedWithAWarning() {
        assertFalse(net.send("skate.fields", null))
        net.on("skate.fields") { _, _ -> }
        assertFalse(net.joinLobby("not-a-number"))
        assertNull(net.spawn("car", position = Vector3f(Float.NaN, 0f, 0f)))
        assertEquals(4, warnings.size, warnings.toString())
        assertTrue(warnings.take(2).all { "belong to the engine" in it })
    }

    @Test
    fun ReplicatedFields_MustBeFieldsOfTheComponent() {
        assertFailsWith<IllegalArgumentException> { ReplicatedFields.register("Probe", listOf("lap"), listOf("speed")) }
        ReplicatedFields.register("Probe", listOf("lap", "speed"), listOf("lap", "lap"))
        try {
            assertEquals(listOf("lap"), ReplicatedFields["script:Probe"])
        } finally {
            ReplicatedFields.unregister("Probe")
        }
        assertEquals(emptyList(), ReplicatedFields["Probe"])
    }
}
