package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionBinding.GamepadAxis
import com.pafoid.skate.engine.input.ActionBinding.GamepadButton
import com.pafoid.skate.engine.input.ActionBinding.Key
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.BindingProfile
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.RebindResult
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import com.pafoid.skate.engine.input.listeners.GamepadConstants as Pad

class ControlSchemesTest {

    @AfterEach
    fun resetScheme() = SkateControls.select(ControlSchemes.DEFAULT.id)

    @Test
    fun theOldSchemeIds_StillResolve() {
        assertEquals(ControlSchemes.FLICK_IT, ControlSchemes.byId("ea_skate"))
        assertEquals(ControlSchemes.FEET, ControlSchemes.byId("session"))
        assertEquals(ControlSchemes.FEET, ControlSchemes.byId("skater_xl"))
        assertEquals(ControlSchemes.BUTTONS, ControlSchemes.byId("thps"))
        assertNull(ControlSchemes.byId("unknown"))
    }

    @Test
    fun flickIt_RightStickPopsAndManuals_AAndXPush_BBrakes_TriggersGrab() {
        assertEquals(
            mapOf(
                SkateActions.PUSH_LEFT to listOf(GamepadButton(Pad.BUTTON_A)),
                SkateActions.PUSH to listOf(GamepadButton(Pad.BUTTON_X)),
                SkateActions.BRAKE to listOf(GamepadButton(Pad.BUTTON_B)),
                SkateActions.STEER to listOf(GamepadAxis(Pad.AXIS_LEFT_X)),
                SkateActions.TRICK_X to listOf(GamepadAxis(Pad.AXIS_RIGHT_X)),
                SkateActions.TRICK_Y to listOf(GamepadAxis(Pad.AXIS_RIGHT_Y, -1f)),
                SkateActions.GRAB_LEFT to listOf(GamepadAxis(Pad.AXIS_LEFT_TRIGGER)),
                SkateActions.GRAB_RIGHT to listOf(GamepadAxis(Pad.AXIS_RIGHT_TRIGGER)),
            ),
            ControlSchemes.FLICK_IT.bindings,
        )
        assertFalse(ControlSchemes.FLICK_IT.stickPushBrake)
    }

    @Test
    fun feet_Gamepad_SticksAreFeet_TriggersTurn() {
        assertEquals(
            mapOf(
                SkateActions.PUSH to listOf(GamepadButton(Pad.BUTTON_A)),
                SkateActions.BRAKE to listOf(GamepadButton(Pad.BUTTON_B)),
                SkateActions.STEER to listOf(GamepadAxis(Pad.AXIS_LEFT_TRIGGER, -1f), GamepadAxis(Pad.AXIS_RIGHT_TRIGGER)),
                SkateActions.TRICK_X to listOf(GamepadAxis(Pad.AXIS_RIGHT_X)),
                SkateActions.TRICK_Y to listOf(GamepadAxis(Pad.AXIS_RIGHT_Y, -1f)),
                SkateActions.FRONT_X to listOf(GamepadAxis(Pad.AXIS_LEFT_X)),
                SkateActions.FRONT_Y to listOf(GamepadAxis(Pad.AXIS_LEFT_Y, -1f)),
                SkateActions.MANUAL to listOf(GamepadButton(Pad.BUTTON_LB)),
            ),
            ControlSchemes.FEET.bindings,
        )
        assertFalse(ControlSchemes.FEET.stickPushBrake)
    }

    @Test
    fun buttons_Gamepad_AOllies_XFlips_StickPushesAndBrakes() {
        assertEquals(
            mapOf(
                SkateActions.STEER to listOf(GamepadAxis(Pad.AXIS_LEFT_X)),
                SkateActions.LEAN to listOf(GamepadAxis(Pad.AXIS_LEFT_Y, -1f)),
                SkateActions.OLLIE to listOf(GamepadButton(Pad.BUTTON_A)),
                SkateActions.FLIP to listOf(GamepadButton(Pad.BUTTON_X)),
                SkateActions.MANUAL to listOf(GamepadButton(Pad.BUTTON_LB)),
            ),
            ControlSchemes.BUTTONS.bindings,
        )
        assertTrue(ControlSchemes.BUTTONS.stickPushBrake)
    }

    @Test
    fun eachScheme_HasNoConflictingBindings() {
        for (scheme in ControlSchemes.all) {
            val map = SkateActions.register(ActionMap(), scheme)
            for ((id, bindings) in scheme.bindings) {
                bindings.forEach { assertEquals(emptyList<Any>(), map.findConflicts(id, it), "${scheme.id} $id $it") }
            }
            assertTrue(scheme.bindings.keys.all { it in SkateActions.ids }, "${scheme.id} binds only skate actions")
        }
    }

    @Test
    fun register_IsANoOpWhenUnchanged_AndASwitchKeepsThePlayersBindings() {
        val map = SkateActions.register(ActionMap(), ControlSchemes.FLICK_IT)
        val revision = map.revision
        SkateActions.register(map, ControlSchemes.FLICK_IT)
        assertEquals(revision, map.revision)

        map.addBinding(SkateActions.MANUAL, GamepadButton(Pad.BUTTON_RB))
        SkateActions.register(map, ControlSchemes.BUTTONS)

        val flip = map.definition(SkateActions.FLIP).orFail()
        assertEquals(ControlSchemes.BUTTONS.bindings[SkateActions.FLIP], flip.defaults)
        assertEquals(emptyList<ActionBinding>(), map.bindings(SkateActions.TRICK_X), "Buttons has no trick stick")
        assertEquals(GamepadButton(Pad.BUTTON_RB), map.bindings(SkateActions.MANUAL).single(), "custom binding kept")
    }

    @Test
    fun select_AnotherScheme_RedefinesTheActions_AnUnknownOneIsTheDefault() {
        val presets = ActionPresets.revision
        SkateControls.select("feet")
        assertEquals(ControlSchemes.FEET, SkateControls.scheme)
        assertNotEquals(presets, ActionPresets.revision, "the skate actions are redefined on the next frame")
        SkateControls.select("unknown")
        assertEquals(ControlSchemes.DEFAULT, SkateControls.scheme)
    }

    /** Older projects saved keys for riding with their bindings; those of another device count for nothing. */
    @Test
    fun aSavedKeyForRiding_IsIgnored_AndAnActionTakesNoNewOne() {
        val map = SkateActions.register(ActionMap())
        val pad = GamepadButton(Pad.BUTTON_A)
        map.loadProfile(BindingProfile(overrides = mapOf(SkateActions.PUSH to listOf(Key(Keys.W), pad))))
        assertEquals(listOf<ActionBinding>(pad), map.bindings(SkateActions.PUSH))
        assertTrue(map.addBinding(SkateActions.PUSH, Key(Keys.S)) is RebindResult.Invalid)
        assertEquals(RebindResult.Success, map.rebind(SkateActions.PUSH, 0, GamepadButton(Pad.BUTTON_LB)))
        assertEquals(listOf<ActionBinding>(GamepadButton(Pad.BUTTON_LB)), map.bindings(SkateActions.PUSH))
    }
}
