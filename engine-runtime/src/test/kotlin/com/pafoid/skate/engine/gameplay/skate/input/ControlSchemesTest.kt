package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionBinding.GamepadAxis
import com.pafoid.skate.engine.input.ActionBinding.GamepadButton
import com.pafoid.skate.engine.input.ActionBinding.Key
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputSchemeTracker
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.removeComponent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import com.pafoid.skate.engine.input.listeners.GamepadConstants as Pad

class ControlSchemesTest {

    @AfterEach
    fun resetScheme() = SkateControls.select(ControlSchemes.DEFAULT.id)

    @Test
    fun threeSchemes_FlickItByDefault_WithTranslatedNames() {
        assertEquals(listOf("flick_it", "feet", "buttons"), ControlSchemes.all.map { it.id })
        assertEquals(ControlSchemes.FLICK_IT, ControlSchemes.DEFAULT)
        assertEquals(ControlSchemes.DEFAULT, SkateControls.scheme)
        for (locale in listOf("en", "fr")) {
            val strings = StringTables.merged(File(Assets.Strings.GAME_STRINGS), locale)
            ControlSchemes.all.forEach { assertTrue(strings.containsKey(it.labelKey), "${it.labelKey} ($locale)") }
        }
    }

    @Test
    fun theOldSchemeIds_StillResolve() {
        assertEquals(ControlSchemes.FLICK_IT, ControlSchemes.byId("ea_skate"))
        assertEquals(ControlSchemes.FEET, ControlSchemes.byId("session"))
        assertEquals(ControlSchemes.FEET, ControlSchemes.byId("skater_xl"))
        assertEquals(ControlSchemes.BUTTONS, ControlSchemes.byId("thps"))
        assertNull(ControlSchemes.byId("unknown"))
    }

    private fun gamepad(scheme: ControlScheme) =
        scheme.bindings.mapValues { (_, list) -> list.filter { it !is Key } }.filterValues { it.isNotEmpty() }

    private fun keyboard(scheme: ControlScheme) =
        scheme.bindings.mapValues { (_, list) -> list.filterIsInstance<Key>() }.filterValues { it.isNotEmpty() }

    @Test
    fun keyboard_IsTheSameInEveryScheme() {
        val expected = mapOf(
            SkateActions.PUSH to listOf(Key(Keys.W)),
            SkateActions.BRAKE to listOf(Key(Keys.S)),
            SkateActions.STEER to listOf(Key(Keys.A, -1f), Key(Keys.D)),
            SkateActions.OLLIE to listOf(Key(Keys.SPACE)),
            SkateActions.FLIP to listOf(Key('J'.code)),
            SkateActions.MANUAL to listOf(Key(Keys.LEFT_CONTROL)),
        )
        ControlSchemes.all.forEach { assertEquals(expected, keyboard(it), it.id) }
    }

    @Test
    fun flickIt_Gamepad_RightStickPopsAndManuals_APushes_BBrakes() {
        assertEquals(
            mapOf(
                SkateActions.PUSH to listOf(GamepadButton(Pad.BUTTON_A)),
                SkateActions.BRAKE to listOf(GamepadButton(Pad.BUTTON_B)),
                SkateActions.STEER to listOf(GamepadAxis(Pad.AXIS_LEFT_X)),
                SkateActions.LEAN to listOf(GamepadAxis(Pad.AXIS_LEFT_Y, -1f)),
                SkateActions.TRICK_X to listOf(GamepadAxis(Pad.AXIS_RIGHT_X)),
                SkateActions.TRICK_Y to listOf(GamepadAxis(Pad.AXIS_RIGHT_Y, -1f)),
            ),
            gamepad(ControlSchemes.FLICK_IT),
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
            gamepad(ControlSchemes.FEET),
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
            gamepad(ControlSchemes.BUTTONS),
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

        map.rebind(SkateActions.MANUAL, 0, ActionBinding.Key('M'.code))
        SkateActions.register(map, ControlSchemes.BUTTONS)

        assertEquals(ControlSchemes.BUTTONS.bindings[SkateActions.FLIP], map.definition(SkateActions.FLIP)!!.defaults)
        assertEquals(emptyList<ActionBinding>(), map.bindings(SkateActions.TRICK_X), "Buttons has no trick stick")
        assertEquals(ActionBinding.Key('M'.code), map.bindings(SkateActions.MANUAL).first(), "custom binding kept")
    }

    @Test
    fun pauseMenuOption_CyclesTheSchemesAndAppliesThem() {
        val option = SkateControls.option()
        assertEquals(SkateControls.OPTION_ID, option.id)
        assertEquals(ControlSchemes.all.map { it.id }, option.values)
        assertEquals("controls.buttons", option.labelKey("buttons"))
        assertEquals("flick_it", option.next("buttons"))

        val presets = ActionPresets.revision
        option.apply("feet")
        assertEquals(ControlSchemes.FEET, SkateControls.scheme)
        assertNotEquals(presets, ActionPresets.revision, "the skate actions are redefined on the next frame")

        option.apply("unknown")
        assertEquals(ControlSchemes.DEFAULT, SkateControls.scheme)
    }

    @Test
    fun skateOptions_AreShownOnlyOverASceneWithASkater() {
        val options = listOf(SkateControls.option(), SkateControls.deviceOption(InputSchemeTracker()))
        val scene = Scene("Level").apply { addChild(GameObject("Ramp")) }
        assertTrue(options.none { it.shownIn(scene) }, "no skater: no skate options")

        val rider = GameObject("Rider").apply { addComponent(SkateStateComponent()) }
        scene.children.first().addChild(rider)
        assertTrue(options.all { it.shownIn(scene) }, "a skater anywhere in the tree shows them")

        rider.removeComponent<SkateStateComponent>()
        assertFalse(SkateControls.hasSkater(scene))
    }
}
