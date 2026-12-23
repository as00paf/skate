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
        val stick = PlayerBindings.adapted(pushedLeft, ActionBinding.GamepadAxis(0), analog = true)
        assertEquals(1f, stick.scale, "a whole stick for a whole stick, not inverted")
        assertEquals(-1f, PlayerBindings.adapted(pushedLeft, ActionBinding.GamepadAxis(1), analog = false).scale)
        assertEquals(-1f, PlayerBindings.adapted(pushedLeft, ActionBinding.GamepadButton(0), analog = false).scale)
        assertEquals(1f, PlayerBindings.adapted(pushedLeft, ActionBinding.Key(Keys.A, -1f), analog = true).scale)
        assertEquals(1f, PlayerBindings.adapted(ActionBinding.GamepadButton(0), pushedLeft, analog = false).scale)
    }
}
