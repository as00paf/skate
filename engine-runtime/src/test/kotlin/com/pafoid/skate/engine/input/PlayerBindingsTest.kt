package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PlayerBindingsTest {
    private class MemoryStore(var saved: Map<String, List<ActionBinding>> = emptyMap()) : PlayerBindingStore {
        override fun read() = saved
        override fun write(bindings: Map<String, List<ActionBinding>>) { saved = bindings }
    }

    private val jump = ActionDefinition(
        "jump", InputContext.GAMEPLAY, "Test",
        defaults = listOf(ActionBinding.Key(Keys.SPACE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_A)),
    )
    private val fire = ActionDefinition(
        "fire", InputContext.GAMEPLAY, "Test", defaults = listOf(ActionBinding.Key(Keys.E)),
    )
    private val map = ActionMap().define(jump).define(fire)
    private val store = MemoryStore()
    private val player = PlayerBindings(map) { store }.also { it.start() }

    private fun rebind(id: String, source: ActionBinding, how: ConflictResolution = ConflictResolution.REJECT) =
        player.rebind(id, source, null, how)

    @Test
    fun Player_RebindReplacesTheBindingOfThatDevice_AndIsStored() {
        assertIs<RebindResult.Success>(rebind("jump", ActionBinding.Key(Keys.Q)))
        assertIs<RebindResult.Success>(rebind("fire", ActionBinding.GamepadButton(GamepadConstants.BUTTON_X)))

        assertEquals(
            listOf(ActionBinding.Key(Keys.Q), ActionBinding.GamepadButton(GamepadConstants.BUTTON_A)),
            map.bindings("jump"),
        )
        assertEquals(2, map.bindings("fire").size, "an action without a gamepad binding gets one more")
        assertEquals(setOf("jump", "fire"), store.saved.keys)
    }

    @Test
    fun Player_ChangesNeverReachTheProject() {
        map.rebind("jump", 0, ActionBinding.Key(Keys.R))
        rebind("jump", ActionBinding.Key(Keys.Q))

        assertEquals(ActionBinding.Key(Keys.R), map.toProfile().overrides.getValue("jump").first())
        assertEquals(ActionBinding.Key(Keys.R), map.bindings("jump", BindingLayer.PROJECT).first())

        player.stop()
        assertEquals(ActionBinding.Key(Keys.R), map.bindings("jump").first(), "after Play the project's binding shows")
        player.start()
        assertEquals(ActionBinding.Key(Keys.Q), map.bindings("jump").first())

        player.reset("jump")
        assertEquals(ActionBinding.Key(Keys.R), map.bindings("jump").first(), "the project's, not the code's")
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun Player_ConflictsAreRejectedSwappedUnboundOrShared() {
        val taken = ActionBinding.Key(Keys.E)
        assertIs<RebindResult.Conflict>(rebind("jump", taken))
        assertTrue(store.saved.isEmpty())

        rebind("jump", taken, ConflictResolution.SHARE)
        assertTrue(taken in map.bindings("jump") && taken in map.bindings("fire"))
        player.resetAll()

        rebind("jump", taken, ConflictResolution.SWAP)
        assertEquals(listOf<ActionBinding>(ActionBinding.Key(Keys.SPACE)), map.bindings("fire"))
        player.resetAll()

        rebind("jump", taken, ConflictResolution.UNBIND_OTHERS)
        assertTrue(map.bindings("fire").isEmpty())
        assertFalse(map.isCustomized("fire"), "the project still binds it")
    }

    @Test
    fun Player_StoredBindingsOfAnActionNotDefinedYet_ApplyOnceItIs_AndAreKept() {
        store.saved = mapOf("dash" to listOf(ActionBinding.Key(Keys.Q)))
        player.start()
        assertTrue(map.bindings("dash").isEmpty())
        rebind("jump", ActionBinding.Key(Keys.R))
        assertEquals(setOf("dash", "jump"), store.saved.keys)

        map.define(ActionDefinition("dash", InputContext.GAMEPLAY, "Test"))
        assertEquals(listOf<ActionBinding>(ActionBinding.Key(Keys.Q)), map.bindings("dash"))
    }

    @Test
    fun Player_WithoutAStore_KeepsTheChangesUntilTheProjectCloses() {
        val memory = PlayerBindings(map) { null }.also { it.start() }
        memory.rebind("jump", ActionBinding.Key(Keys.Q), null, ConflictResolution.REJECT)
        memory.stop()
        memory.start()
        assertEquals(ActionBinding.Key(Keys.Q), map.bindings("jump").first())
        memory.storeChanged()
        assertEquals(jump.defaults, map.bindings("jump"))
    }

    @Test
    fun Player_AReplacedDirectionIsKept() {
        CharacterActions.register(map)
        val left = map.bindings(CharacterActions.MOVE_X).indexOf(ActionBinding.Key(Keys.A, -1f))
        player.rebind(CharacterActions.MOVE_X, ActionBinding.Key(Keys.LEFT), left, ConflictResolution.REJECT)
        assertEquals(ActionBinding.Key(Keys.LEFT, -1f), map.bindings(CharacterActions.MOVE_X)[left])
        assertEquals(ActionBinding.Key(Keys.D), map.bindings(CharacterActions.MOVE_X).first())

        val pushedLeft = ActionBinding.GamepadAxis(GamepadConstants.AXIS_RIGHT_X, -1f)
        val stick = pushedLeft.inPlaceOf(ActionBinding.GamepadAxis(0), analog = true)
        assertEquals(1f, stick.scale, "a whole stick for a whole stick, not inverted")
        assertEquals(-1f, pushedLeft.inPlaceOf(ActionBinding.GamepadAxis(1), analog = false).scale)
        assertEquals(-1f, pushedLeft.inPlaceOf(ActionBinding.GamepadButton(0), analog = false).scale)
        assertEquals(1f, pushedLeft.inPlaceOf(ActionBinding.Key(Keys.A, -1f), analog = true).scale)
        assertEquals(1f, ActionBinding.GamepadButton(0).inPlaceOf(pushedLeft, analog = false).scale)
    }

    private val steer = ActionDefinition(
        "steer", InputContext.GAMEPLAY, "Test", kind = ActionKind.AXIS,
        defaults = listOf(
            ActionBinding.Key(Keys.D), ActionBinding.Key(Keys.A, -1f), ActionBinding.Key(Keys.RIGHT),
            ActionBinding.Key(Keys.LEFT, -1f), ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_X),
        ),
    )

    @Test
    fun Player_AnInputTheActionHasInAnotherSlot_IsRefused_AndNoSlotIsLost() {
        map.define(steer)
        val refusing = ConflictResolution.entries - ConflictResolution.SWAP
        refusing.forEach { how ->
            val result = player.rebind("steer", ActionBinding.Key(Keys.D), 1, how)
            assertEquals(steer.defaults, map.bindings("steer"), "$how")
            assertEquals(listOf("steer"), assertIs<RebindResult.Conflict>(result).conflicts.map { it.actionId })
        }
        assertTrue(store.saved.isEmpty())
        assertIs<RebindResult.Success>(player.rebind("steer", ActionBinding.Key(Keys.D), 0, ConflictResolution.REJECT))
    }

    @Test
    fun Player_SwapInsideAnAction_TradesTheTwoSlots_AndKeepsTheirDirections() {
        map.define(steer)
        assertIs<RebindResult.Success>(player.rebind("steer", ActionBinding.Key(Keys.D), 1, ConflictResolution.SWAP))
        assertEquals(
            listOf(ActionBinding.Key(Keys.A), ActionBinding.Key(Keys.D, -1f)) + steer.defaults.drop(2),
            map.bindings("steer"),
        )
    }

    @Test
    fun Player_SwapWithAnotherAction_KeepsItsSlotsAndDirections() {
        map.define(steer)
        rebind("jump", ActionBinding.Key(Keys.A), ConflictResolution.SWAP)
        assertEquals(
            steer.defaults.toMutableList().also { it[1] = ActionBinding.Key(Keys.SPACE, -1f) },
            map.bindings("steer"),
        )
    }
}
