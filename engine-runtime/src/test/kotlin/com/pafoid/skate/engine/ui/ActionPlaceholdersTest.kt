package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.skate.input.ControlScheme
import com.pafoid.skate.engine.gameplay.skate.input.ControlSchemes
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ConflictResolution
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.RebindResult
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals

class ActionPlaceholdersTest {

    private val en = tables("bindings.properties", "hud.properties")
    private val fr = en + tables("bindings_fr.properties", "hud_fr.properties")

    private fun tables(vararg names: String): Map<String, String> = names.fold(emptyMap()) { acc, name ->
        val p = Properties()
        File("assets/Data/strings/game/$name").reader(Charsets.UTF_8).use { p.load(it) }
        acc + p.stringPropertyNames().associateWith { p.getProperty(it) }
    }

    private val map = ActionMap().also { UiActions.bindDefaults(it) }
    private var scheme = InputScheme.KEYBOARD_MOUSE
    private var table = en
    private var locale = "en"
    private val placeholders = ActionPlaceholders({ map }, { scheme }, { table[it] }, { locale })

    @Test
    fun PauseShowsEscOnKeyboardAndStartOnGamepad_AndFollowsDeviceSwitch() {
        assertEquals("Press Esc to pause", placeholders.expand(table.getValue("pause.hint")))
        scheme = InputScheme.GAMEPAD
        assertEquals("Press Start to pause", placeholders.expand(table.getValue("pause.hint")))
        scheme = InputScheme.KEYBOARD_MOUSE
        assertEquals("Press Esc to pause", placeholders.expand(table.getValue("pause.hint")))
    }

    @Test
    fun RebindShowsOnNextExpand() {
        assertEquals("Esc", placeholders.expand("{action:ui.pause}"))
        assertEquals(RebindResult.Success, map.rebind(UiActions.PAUSE, 0, ActionBinding.Key('P'.code), ConflictResolution.REJECT))
        assertEquals("P", placeholders.expand("{action:ui.pause}"))
        map.reset(UiActions.PAUSE)
        assertEquals("Esc", placeholders.expand("{action:ui.pause}"))
    }

    @Test
    fun LocaleSwitchUsesTheTranslation() {
        assertEquals("Esc", placeholders.expand("{action:ui.pause}"))
        table = fr; locale = "fr"
        assertEquals("Appuyez sur Échap pour mettre en pause", placeholders.expand(table.getValue("pause.hint")))
    }

    @Test
    fun SeveralBindingsOfTheSchemeAreJoined_AndAxesAreDirectional() {
        map.define(ActionDefinition("game.jump", InputContext.GAMEPLAY, "Test", defaults = listOf(
            ActionBinding.Key(' '.code), ActionBinding.MouseButton(0), ActionBinding.GamepadButton(GamepadConstants.BUTTON_A),
        )))
        assertEquals("Space / Left Click", placeholders.expand("{action:game.jump}"))
        scheme = InputScheme.GAMEPAD
        assertEquals("A", placeholders.expand("{action:game.jump}"))
        assertEquals("D-pad Up / Left Stick Up", placeholders.expand("{action:ui.up}"))
    }

    @Test
    fun AStickThatDrivesBothDirections_IsNamedAsAWhole_InEveryLanguage() {
        map.define(ActionDefinition(
            "game.steer", InputContext.GAMEPLAY, "Test", kind = ActionKind.AXIS,
            defaults = listOf(ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_X)),
        ))
        scheme = InputScheme.GAMEPAD
        assertEquals("Left Stick", placeholders.expand("{action:game.steer}"))
        table = fr; locale = "fr"
        assertEquals("Stick gauche", placeholders.expand("{action:game.steer}"))
    }

    @Test
    fun JoinedActions_NameAnInputTheyShareOnce() {
        CharacterActions.register(map)
        val move = "{action:moveY} / {action:moveX}   move, {action:moveX} turns, {action:nope} / {action:moveX}"
        assertEquals("W / S / D / A   move, D / A turns, {action:nope} / D / A", placeholders.expand(move))
        scheme = InputScheme.GAMEPAD
        assertEquals("Left Stick   move, Left Stick turns, {action:nope} / Left Stick", placeholders.expand(move))
    }

    @Test
    fun NoBindingInTheActiveSchemeFallsBackToTheOther_UnknownActionStaysAsWritten() {
        map.define(ActionDefinition("game.pad_only", InputContext.GAMEPLAY, "Test",
            defaults = listOf(ActionBinding.GamepadButton(GamepadConstants.BUTTON_Y))))
        assertEquals("Y", placeholders.expand("{action:game.pad_only}"))
        assertEquals("Hit {action:nope} now", placeholders.expand("Hit {action:nope} now"))
        assertEquals("plain text", placeholders.expand("plain text"))
    }

    @Test
    fun AGamepadTextIsShown_OnlyOnTheGamepad_AndOnlyWhereTheTableHasOne() {
        table = mapOf("run" to "Shift", "run.gamepad" to "Left Stick", "jump" to "Jump")
        assertEquals(listOf("run", "jump"), listOf("run", "jump").map(placeholders::keyFor))
        scheme = InputScheme.GAMEPAD
        assertEquals(listOf("run.gamepad", "jump"), listOf("run", "jump").map(placeholders::keyFor))
    }

    @Test
    fun OnAGamepad_ASkateTrickWithoutAButton_IsNamedByItsStickMove_InEveryControlScheme() {
        val actions = with(SkateActions) { listOf(PUSH, BRAKE, STEER, OLLIE, FLIP, MANUAL) }
        fun shown(controls: ControlScheme): List<String> {
            SkateActions.register(map, controls)
            return actions.map { placeholders.expand("{action:$it}") }
        }
        val keys = listOf("W", "S", "A / D", "Space", "J", "Left Ctrl")
        ControlSchemes.all.forEach { assertEquals(keys, shown(it), it.id) }
        scheme = InputScheme.GAMEPAD
        val flick = listOf(
            "Right Stick down, then up", "Right Stick down, then up and to a side", "Right Stick half down",
        )
        assertEquals(listOf("A", "B", "Left Stick") + flick, shown(ControlSchemes.FLICK_IT))
        val feet = listOf("Right Stick down and Left Stick up", "Right Stick down and Left Stick up to a side", "LB")
        assertEquals(listOf("A", "B", "LT / RT") + feet, shown(ControlSchemes.FEET))
        val buttons = listOf("Left Stick up", "Left Stick down", "Left Stick", "A", "X", "LB")
        assertEquals(buttons, shown(ControlSchemes.BUTTONS))
        table = fr
        locale = "fr"
        assertEquals("Stick gauche en haut", placeholders.expand("{action:${SkateActions.PUSH}}"))
    }

    @Test
    fun MissingTablesUseTheEnglishFallbackNames() {
        table = emptyMap()
        assertEquals("Escape", placeholders.expand("{action:ui.pause}"))
    }

    @Test
    fun UiRender_TextAndButtonLabelsExpandPlaceholders() {
        val strings = mockk<StringManager>()
        every { strings.getString("pause.hint") } returns en.getValue("pause.hint")
        every { strings.getString("pause.resume") } returns "Resume ({action:ui.pause})"
        val drawn = mutableListOf<String>()
        val font = object : UiFont {
            override fun measure(text: String, size: Float) = 0f
            override fun draw(list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float): Float {
                drawn += text
                return 0f
            }
        }
        val system = UiRenderSystem({ null }, strings, { font }, { null }, actions = placeholders)
        val c = GameObject("canvas").apply { addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL)) }
        c.addChild(GameObject("t").apply {
            addComponent(UIElementComponent().placed(0f, 0f, 0f, 0f, 300f, 60f))
            addComponent(UITextComponent(key = "pause.hint"))
        })
        c.addChild(GameObject("b").apply {
            addComponent(UIElementComponent().placed(0f, 0f, 0f, 100f, 300f, 60f))
            addComponent(UIButtonComponent(labelKey = "pause.resume"))
        })
        UiLayoutSystem(screen = { UiScreenSize(1280, 720) }).layoutCanvas(c, UiScreenSize(1280, 720))
        system.draw(UiDrawList(), listOf(c))
        assertEquals(listOf("Press Esc to pause", "Resume (Esc)"), drawn)
        drawn.clear()
        scheme = InputScheme.GAMEPAD
        system.draw(UiDrawList(), listOf(c))
        assertEquals(listOf("Press Start to pause", "Resume (Start)"), drawn)
    }

    @Test
    fun `pattern escapes every brace so Android's regex engine accepts it`() {
        val source = ActionPlaceholders.PATTERN_SOURCE
        val bare = Regex("""(?<!\\)[{}]""").findAll(source).map { it.range.first }.toList()
        assertEquals(emptyList(), bare, "unescaped brace in $source")
        assertEquals("jump", Regex(source).find("Press {action:jump} now")?.groupValues?.get(1))
    }
}
