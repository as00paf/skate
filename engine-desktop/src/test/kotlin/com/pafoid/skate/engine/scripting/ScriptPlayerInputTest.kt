package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.DeadZoneSettings
import com.pafoid.skate.engine.input.FakeInputBackend
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.LocalPlayers
import com.pafoid.skate.engine.input.ProviderRawInput
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.ReaderScriptInput
import com.pafoid.skate.engine.scripting.runtime.ScriptInputScope
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** `ctx.input.player(n)`: one gamepad per local player; the keyboard stays with `ctx.input`. */
class ScriptPlayerInputTest {
    private val backend = FakeInputBackend()
    private val provider = InputProvider(mockk<LoggerService>(relaxed = true), backend).also {
        it.attach()
        it.initializeGamepad()
    }
    private val actions = ActionMap().define(
        ActionDefinition(
            "fire", InputContext.GAMEPLAY, "Test",
            defaults = listOf(ActionBinding.Key(Keys.SPACE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_A)),
        )
    )
    private val stack = InputContextStack.withDefaults()
    private val players = LocalPlayers(provider, actions, stack) { DeadZoneSettings() }
    private val single = ActionInputReader(ProviderRawInput(provider), actions, contexts = stack)
    private val input = ReaderScriptInput(single, players)
    private val first = FakeInputBackend.Pad("First")
    private val second = FakeInputBackend.Pad("Second")

    private fun frame() {
        provider.refreshGamepadState()
        single.update()
        players.update()
    }

    private fun space(down: Boolean) =
        backend.keys.orFail().keyCallback(0L, Keys.SPACE, 0, if (down) KeyAction.PRESS else KeyAction.RELEASE, 0)

    @Test
    fun ScriptPlayer_ReadsOnlyThatPlayersGamepad_KeyboardStaysWithCtxInput() {
        backend.plug(0, first); backend.plug(1, second)
        second.buttons[GamepadConstants.BUTTON_A] = true
        space(true)
        frame()
        assertEquals(2, input.playerCount)
        assertTrue(input.player(1).isActionDown("fire"))
        assertFalse(input.player(0).isActionDown("fire"), "the keyboard's Space belongs to no player")
        assertFalse(input.player(0).isKeyDown(Keys.SPACE) || input.player(1).isKeyDown(Keys.SPACE))
        assertTrue(input.isKeyDown(Keys.SPACE))
        assertTrue(input.isActionDown("fire"), "single player still reads the keyboard")
        assertSame(input.player(1), input.player(1))
    }

    @Test
    fun ScriptPlayer_UnpluggedPlayerIsNotConnectedAndNeutral() {
        backend.plug(0, first); backend.plug(1, second)
        first.buttons[GamepadConstants.BUTTON_A] = true
        frame()
        assertTrue(input.player(0).isConnected && input.player(0).isActionDown("fire"))
        backend.unplug(0)
        frame()
        assertFalse(input.player(0).isConnected)
        assertEquals(0f, input.player(0).action("fire"))
        assertTrue(input.player(1).isConnected)
        assertEquals(1, input.playerCount)
        assertTrue(input.isConnected, "the single-player input is always connected")
    }

    @Test
    fun ScriptPlayer_IsConnectedDefaultsToTrue_TheInertPlayerViewIsNot() {
        val minimal = object : ScriptInput {
            override fun isKeyDown(key: Int) = false
            override fun isKeyPressed(key: Int) = false
            override fun isKeyReleased(key: Int) = false
            override fun isMouseButtonDown(button: Int) = false
            override fun action(name: String) = 0f
        }
        assertTrue(minimal.isConnected, "a single-player input that does not override isConnected is connected")
        assertFalse(minimal.player(0).isConnected, "the inert player view never is")
        assertEquals(0, minimal.playerCount)
    }

    @Test
    fun ScriptPlayer_IndexOutOfRangeThrows_WithoutPlayersViewsAreInert() {
        assertFailsWith<IllegalArgumentException> { input.player(4) }
        assertFailsWith<IllegalArgumentException> { input.player(-1) }
        val noPlayers = ReaderScriptInput(single)
        assertFalse(noPlayers.player(0).isConnected)
        assertEquals(0f, noPlayers.player(0).action("fire"))
        assertEquals(0, noPlayers.playerCount)
        assertFalse(NoOpScriptInput.player(1).isConnected)
    }

    @Test
    fun ScriptPlayer_ContextsPushedThroughAPlayerAreTheScriptsAndPoppedWithIt() {
        val scope = ScriptInputScope(input, stack, "script:test")
        val vehicle = InputContext("vehicle")
        val handle = scope.player(1).pushContext("vehicle", 10, "consume")
        assertTrue(handle > 0)
        assertEquals(1, stack.entries().count { it.context == vehicle })
        assertEquals(1, scope.heldCount)
        scope.releaseContexts()
        assertEquals(0, stack.entries().count { it.context == vehicle })
    }

    /** Runs [source] (file [path]) once on [host] with this test's input; what the script logs. */
    private fun run(host: ScriptHost, path: String, source: String): List<String> {
        backend.plug(0, first); backend.plug(1, second)
        second.buttons[GamepadConstants.BUTTON_A] = true
        frame()
        val logs = mutableListOf<String>()
        val errors = mutableListOf<ScriptError>()
        val component = ScriptComponent(path)
        GameObject("e").apply { addComponent(Transform()); addComponent(component) }
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(input = input, inputContexts = stack),
            sceneRoot = { Scene() },
            onError = { errors += it },
            logSink = { _, m -> logs += m },
            readSource = { source },
        )
        runtime.update(listOf(component), 0.01f)
        runtime.stop()
        assertEquals(emptyList(), errors)
        return logs
    }

    @Test
    fun LuaHost_ReadsAPlayersInput() {
        val logs = run(
            LuaScriptHost(), "p.lua",
            """
            function onCreate(ctx)
              local p2 = ctx.input.player(1)
              local fire = tostring(p2.isActionDown("fire"))
              ctx.log.info("p2 " .. fire .. " " .. tostring(p2.isConnected))
              ctx.log.info("p1 " .. tostring(ctx.input.player(0).isActionDown("fire")))
              ctx.log.info("count " .. ctx.input.playerCount)
            end
            """.trimIndent(),
        )
        assertTrue(logs.any { it.contains("p2 true true") }, "$logs")
        assertTrue(logs.any { it.contains("p1 false") }, "$logs")
        assertTrue(logs.any { it.contains("count 2") }, "$logs")
    }

    @Test
    fun TypeScriptHost_ReadsAPlayersInput() {
        val host = TypeScriptHost()
        val logs = try {
            run(
                host, "p.ts",
                """
                export function onCreate(ctx: any) {
                  const p2 = ctx.input.player(1);
                  ctx.log.info("p2 " + p2.isActionDown("fire") + " " + p2.isConnected);
                  ctx.log.info("p1 " + ctx.input.player(0).isActionDown("fire"));
                  ctx.log.info("count " + ctx.input.playerCount);
                }
                """.trimIndent(),
            )
        } finally {
            host.close()
        }
        assertTrue(logs.any { it.contains("p2 true true") }, "$logs")
        assertTrue(logs.any { it.contains("p1 false") }, "$logs")
        assertTrue(logs.any { it.contains("count 2") }, "$logs")
    }
}
