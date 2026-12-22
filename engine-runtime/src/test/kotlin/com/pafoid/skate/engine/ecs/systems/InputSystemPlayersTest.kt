package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.events.PlayerDeviceConnected
import com.pafoid.skate.engine.events.PlayerDeviceLost
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.input.FakeInputBackend
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** Local multiplayer: one gamepad per player, the keyboard stays single-player. */
class InputSystemPlayersTest {
    private val dt = 1f / 60f
    private val backend = FakeInputBackend()
    private val provider = InputProvider(mockk<LoggerService>(relaxed = true), backend).also { it.attach() }
    private val events = EventSystem()
    private val scene = Scene("Doubles").also { it.isRunning = true }
    private val system = InputSystem(provider, events).also {
        CharacterActions.register(it.actionMap)
        it.init(scene)
    }
    private val sampler = InputSampleSystem(
        system.reader, contexts = system.contexts, actionMap = system.actionMap,
        playerReader = system.players::readerOrNull,
    )
    private val pilotPad = FakeInputBackend.Pad("Pilot")
    private val gunnerPad = FakeInputBackend.Pad("Gunner")

    private fun spawn(name: String, player: Int) =
        InputStateComponent(player = player).also { scene.children.add(GameObject(name).addComponent(it)) }

    private fun frame() {
        system.update(dt)
        sampler.update(dt)
    }

    private fun key(key: Int, down: Boolean) =
        backend.keys.orFail().keyCallback(0L, key, 0, if (down) KeyAction.PRESS else KeyAction.RELEASE, 0)

    @Test
    fun Players_TwoPadsDriveTwoEntities_TheKeyboardDrivesTheSinglePlayerEntityOnly() {
        val pilot = spawn("Pilot", 0)
        val gunner = spawn("Gunner", 1)
        val solo = spawn("Solo", -1)
        sampler.init(scene)
        backend.plug(0, pilotPad); backend.plug(1, gunnerPad)
        pilotPad.axes[GamepadConstants.AXIS_LEFT_X] = -1f
        gunnerPad.axes[GamepadConstants.AXIS_LEFT_X] = 1f
        key(Keys.W, true)
        frame()

        assertEquals(-1f, pilot.moveDirection.x)
        assertEquals(0f, pilot.moveDirection.y, "the keyboard's W reaches no player")
        assertEquals(1f, gunner.moveDirection.x)
        assertEquals(1f, solo.moveDirection.y, "single player still reads the keyboard")
        assertFalse(pilot.digitalMove)
    }

    @Test
    fun Players_ActionEdgesArePerPlayer() {
        backend.plug(0, pilotPad); backend.plug(1, gunnerPad)
        val p0 = system.players.reader(0)
        val p1 = system.players.reader(1)
        frame()
        assertFalse(p0.wasActionPressed(CharacterActions.JUMP) || p1.wasActionPressed(CharacterActions.JUMP))
        gunnerPad.buttons[GamepadConstants.BUTTON_A] = true
        frame()
        assertTrue(p1.wasActionPressed(CharacterActions.JUMP))
        assertFalse(p0.wasActionPressed(CharacterActions.JUMP))
        frame()
        assertFalse(p1.wasActionPressed(CharacterActions.JUMP), "held, not pressed again")
        assertTrue(p1.isActionDown(CharacterActions.JUMP))
    }

    @Test
    fun Players_UnplugPublishesLost_ThatPlayerGoesNeutral_ReplugGivesTheSeatBack() {
        val connected = ArrayList<Int>()
        val lost = ArrayList<Int>()
        events.subscribe<PlayerDeviceConnected> { connected += it.player }
        events.subscribe<PlayerDeviceLost> { lost += it.player }
        backend.plug(0, pilotPad); backend.plug(1, gunnerPad)
        pilotPad.axes[GamepadConstants.AXIS_LEFT_X] = -1f
        gunnerPad.axes[GamepadConstants.AXIS_LEFT_X] = 1f
        frame()
        assertEquals(2, system.players.connected)

        backend.unplug(0)
        frame()
        assertEquals(listOf(0), lost)
        assertFalse(system.players.isConnected(0))
        assertEquals(0f, system.players.reader(0).actionValue(CharacterActions.MOVE_X))
        assertEquals(1f, system.players.reader(1).actionValue(CharacterActions.MOVE_X), "player 2 keeps their pad")

        backend.plug(3, pilotPad)
        frame()
        assertEquals(listOf(0, 1, 0), connected)
        assertEquals(-1f, system.players.reader(0).actionValue(CharacterActions.MOVE_X))
    }

    @Test
    fun Players_TwoPlayerTimelineDrivesTwoEntitiesWithNoPads() {
        val pilot = spawn("Pilot", 0)
        val gunner = spawn("Gunner", 1)
        val solo = spawn("Solo", -1)
        sampler.init(scene)
        val unknown = system.playTimeline(
            InputTimeline.parse(
                """
                {"frame": 0, "player": 0, "action": "moveX", "value": -1}
                {"frame": 0, "player": 1, "action": "moveX", "value": 0.5}
                {"frame": 1, "player": 1, "action": "jump", "tap": true}
                """.trimIndent()
            )
        )
        assertEquals(emptyList<String>(), unknown)
        frame()
        assertEquals(-1f, pilot.moveDirection.x)
        assertEquals(0.5f, gunner.moveDirection.x)
        assertEquals(0f, solo.moveDirection.x)
        frame()
        assertTrue(gunner.jumpPressed)
        assertFalse(pilot.jumpPressed || solo.jumpPressed)

        system.stopTimeline()
        frame()
        assertEquals(0f, pilot.moveDirection.x + gunner.moveDirection.x)
    }

    @Test
    fun Players_OutOfRangeIndexThrows_OrNullAndTheEntityStaysNeutral() {
        assertThrows<IllegalArgumentException> { system.players.reader(4) }
        assertNull(system.players.readerOrNull(-2))
        val stray = spawn("Stray", 9)
        sampler.init(scene)
        backend.plug(0, pilotPad)
        pilotPad.axes[GamepadConstants.AXIS_LEFT_X] = 1f
        frame()
        assertEquals(0f, stray.moveDirection.x)
    }
}
