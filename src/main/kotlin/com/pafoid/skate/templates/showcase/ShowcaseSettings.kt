package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectContext
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiModal
import com.pafoid.skate.engine.ui.UiModalStyle
import com.pafoid.skate.engine.ui.UiScreenMatch
import org.joml.Vector4f

object ShowcaseSettings {

    const val SCRIPT = "ShowcaseSettings.kts"
    const val CONTROLLER = "[UI] SettingsController"
    const val CANVAS = "[UI] Settings canvas"
    const val OPEN_BUTTON = "SettingsButton"
    const val OPEN_ACTION = "showcase.settings"

    const val VOLUME = "SettingsVolume"
    const val VOLUME_SLIDER = "SettingsVolumeSlider"
    const val MUSIC = "SettingsMusic"
    const val MUSIC_SLIDER = "SettingsMusicSlider"
    const val EFFECTS = "SettingsEffects"
    const val EFFECTS_SLIDER = "SettingsEffectsSlider"
    const val FRAME_RATE = "SettingsFrameRate"
    const val FRAME_RATE_DOWN = "SettingsFrameRateDown"
    const val FRAME_RATE_UP = "SettingsFrameRateUp"
    const val DISPLAY = "SettingsDisplay"
    const val DISPLAY_SWITCH = "SettingsDisplaySwitch"
    const val PING = "SettingsPing"
    const val PING_CHANGE = "SettingsPingChange"
    const val PING_ADD = "SettingsPingAdd"
    const val PING_RESET = "SettingsPingReset"
    const val PING_REMOVE = "SettingsPingRemove"
    const val PING_KEYS = 4
    const val PRESSES = "SettingsPresses"
    const val STATUS = "SettingsStatus"
    const val CLOSE = "SettingsClose"

    private const val CONTEXT = "showcase.settings"
    private const val BACK_ACTION = "showcase.settings.back"

    private const val PRIORITY_ABOVE_UI = 2000
    private const val SORT_ORDER = 60

    private const val WIDTH = 1060f
    private const val HEIGHT = 850f
    private const val PADDING = 40f
    private const val INNER_WIDTH = WIDTH - 2 * PADDING
    private const val ROW = 60f
    private const val SPACING = 14f
    private const val BUTTON = 140f
    private const val BUTTON_GAP = 12f
    private const val KEY_BUTTON = 180f
    private const val SLIDER = 2 * BUTTON + BUTTON_GAP
    private const val VOLUME_STEP = 0.05f
    private const val LINE = 32f
    private const val FONT = 30f
    private const val SMALL_FONT = 22f
    private const val TITLE_FONT = 44f

    private val STYLE = UiModalStyle(WIDTH, HEIGHT, PADDING, 30f, SPACING, dimAlpha = 0.45f)
    private val HINT = Vector4f(0.75f, 0.8f, 0.9f, 1f)
    private val HIGHLIGHT = Vector4f(1f, 0.85f, 0.35f, 1f)

    val STRING_KEYS = listOf(
        "title", "open", "volume", "music", "effects", "less", "more", "switch", "display.note", "ping",
        "change", "add",
        "reset.button", "remove", "key", "none", "presses", "hint", "listening", "cancelled", "bound", "swapped",
        "added", "already", "shared", "full", "removed", "refused", "reset", "reset.help", "close",
    ).map { "showcase.settings.$it" }

    val INPUT_CONTEXT = ProjectContext(CONTEXT, "Showcase settings", PRIORITY_ABOVE_UI)

    fun inputActions(): List<ProjectAction> = listOf(
        ProjectAction(
            id = OPEN_ACTION, name = "Settings screen", category = "Showcase",
            defaults = listOf(ActionBinding.Key('M'.code)),
        ),
        ProjectAction(
            id = BACK_ACTION, name = "Settings screen: back", context = CONTEXT, category = "Showcase",
            defaults = listOf(
                ActionBinding.Key(Keys.ESCAPE),
                ActionBinding.GamepadButton(GamepadConstants.BUTTON_B),
                ActionBinding.GamepadButton(GamepadConstants.BUTTON_START),
            ),
        ),
    )

    fun controller(assets: String): GameObject =
        GameObject(CONTROLLER).addComponent(ScriptComponent(assets + "Scripts/" + SCRIPT))

    fun screen(): GameObject = UiModal.panel(CANVAS, SORT_ORDER, "SettingsPanel", STYLE) {
        addChild(title())
        val volume = volumeSlider(VOLUME_SLIDER)
        volume.getComponent<UIElementComponent>()?.initialFocus = true
        addChild(row(VOLUME, "showcase.settings.volume", volume))
        addChild(row(MUSIC, "showcase.settings.music", volumeSlider(MUSIC_SLIDER)))
        addChild(row(EFFECTS, "showcase.settings.effects", volumeSlider(EFFECTS_SLIDER)))
        addChild(
            row(
                FRAME_RATE, "frameRate.project",
                button(FRAME_RATE_DOWN, "showcase.settings.less"),
                button(FRAME_RATE_UP, "showcase.settings.more"),
            ),
        )
        addChild(row(DISPLAY, "display.windowed", button(DISPLAY_SWITCH, "showcase.settings.switch")))
        addChild(line("SettingsDisplayNote", "showcase.settings.display.note", HINT))
        addChild(
            row(
                PING, "showcase.settings.ping",
                button(PING_CHANGE, "showcase.settings.change"),
                button(PING_ADD, "showcase.settings.add"),
                button(PING_RESET, "showcase.settings.reset.button"),
            ),
        )
        val keys = List(PING_KEYS) { button("$PING_REMOVE${it + 1}", "showcase.settings.key", KEY_BUTTON) }
        addChild(row("SettingsPingKeys", "showcase.settings.remove", keys))
        addChild(line(PRESSES, "showcase.settings.presses", HINT))
        addChild(line(STATUS, "showcase.settings.hint", HIGHLIGHT))
        val close = UIButtonComponent("showcase.settings.close", fontSize = FONT)
        addChild(node(CLOSE, 0f, INNER_WIDTH).addComponent(close))
    }.apply { getComponent<UICanvasComponent>()?.screenMatch = UiScreenMatch.EXPAND }

    private fun row(name: String, key: String, vararg controls: GameObject) = row(name, key, controls.asList())

    private fun row(name: String, key: String, controls: List<GameObject>) =
        GameObject("${name}Row").addComponent(UIElementComponent().placed(0f, 0f, 0f, 0f, INNER_WIDTH, ROW)).apply {
            val placed = controls.map { it.requireComponent<UIElementComponent>() }
            val left = INNER_WIDTH - placed.map { it.width + BUTTON_GAP }.sum()
            val text = UITextComponent(key, listOf(""), fontSize = FONT)
            addChild(node(name, 0f, left).addComponent(text))
            placed.fold(left + BUTTON_GAP) { x, element ->
                element.x = x
                x + element.width + BUTTON_GAP
            }
            controls.forEach { addChild(it) }
        }

    private fun volumeSlider(name: String) =
        node(name, 0f, SLIDER).addComponent(UISliderComponent(0f, 1f, 1f, VOLUME_STEP))

    private fun button(name: String, key: String, width: Float = BUTTON) =
        node(name, 0f, width).addComponent(UIButtonComponent(key, fontSize = SMALL_FONT))

    private fun title() = node("SettingsTitle", 0f, INNER_WIDTH)
        .addComponent(UITextComponent("showcase.settings.title", fontSize = TITLE_FONT, alignX = 0.5f))

    private fun line(name: String, key: String, color: Vector4f) =
        GameObject(name).addComponent(UIElementComponent().placed(0f, 0f, 0f, 0f, INNER_WIDTH, LINE))
            .addComponent(UITextComponent(key, listOf(""), color, SMALL_FONT))

    private fun node(name: String, x: Float, width: Float) =
        GameObject(name).addComponent(UIElementComponent().placed(0f, 0f, x, 0f, width, ROW))
}
