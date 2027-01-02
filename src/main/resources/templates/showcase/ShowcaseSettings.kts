// Feature Showcase: a settings screen made by a script (ctx.game, ctx.controls). The Settings button or M
// (showcase.settings) opens it; Esc, gamepad B, Start, M or Close close it.
// - Volume, frame rate and display are ctx.game.masterVolume, frameRate and fullscreen: the pause menu's own values,
//   saved with the player's settings, so the next start keeps them.
// - Music and Effects are ctx.game.musicVolume and effectsVolume, saved the same way: the player's share of the Music and
//   Effects buses, on top of the project's mix. A sound follows the one its Audio Source plays on.
// - Each volume is a slider: "ui.value_changed" brings what the player set (drag, click, left and right), and the script
//   writes the slider's value when the volume changed elsewhere (the pause menu).
// - Change waits for the next key or button (ctx.controls.listen) and gives it to "showcase.ping". An action that
//   already used it gets the old one (swap). Reset gives every action the project's bindings back.
// - Add waits the same way and gives Ping one more key (ctx.controls.add); an action that uses it keeps it (share).
//   The Remove line has one button for each key Ping has; it takes that key away (ctx.controls.remove).
// - "ui.hover_changed" says which button the mouse is over: on Reset, the last line explains it.
// While the screen is open its own input context keeps Esc and Start for itself, so the pause menu stays closed.
import kotlin.reflect.KMutableProperty1

val screen = "[UI] Settings canvas"
val ping = "showcase.ping"
val removeButton = "SettingsPingRemove"
val removeButtons = 4
val listenSeconds = 10f

var inputContext = -1
var presses = 0
var status = "showcase.settings.hint"
var statusArgs = listOf<String>()

class Volume(val name: String, val key: String, val level: KMutableProperty1<ScriptGame, Float>)

val volumes = listOf(
    Volume("SettingsVolume", "volume", ScriptGame::masterVolume),
    Volume("SettingsMusic", "music", ScriptGame::musicVolume),
    Volume("SettingsEffects", "effects", ScriptGame::effectsVolume),
)

fun element(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiElement::class)

fun isOpen(ctx: ScriptContext) = element(ctx, screen)?.visible == true

fun show(ctx: ScriptContext, name: String, key: String, args: List<String> = emptyList()) {
    ctx.scene.find(name)?.getComponent(ScriptUiText::class)?.let {
        it.key = key
        it.args = args
    }
}

fun say(key: String, vararg args: String) {
    status = "showcase.settings.$key"
    statusArgs = args.toList()
}

fun pingKeys(ctx: ScriptContext) = ctx.controls.action(ping)?.bindings ?: emptyList()

// The buttons fill from the right, under Change, Add and Reset, so Down reaches them.
fun slotOf(ctx: ScriptContext, button: Int) = pingKeys(ctx).size - removeButtons + button - 1

fun refresh(ctx: ScriptContext) {
    for (volume in volumes) {
        val value = volume.level.get(ctx.game)
        ctx.scene.find("${volume.name}Slider")?.getComponent(ScriptUiSlider::class)?.value = value
        show(ctx, volume.name, "showcase.settings.${volume.key}", listOf("${Math.round(value * 100f)}"))
    }
    show(ctx, "SettingsFrameRate", "frameRate.${ctx.game.frameRate}")
    show(ctx, "SettingsDisplay", if (ctx.game.fullscreen) "display.fullscreen" else "display.windowed")
    val keys = pingKeys(ctx).joinToString(" / ") { it.name }.ifEmpty { "@showcase.settings.none" }
    show(ctx, "SettingsPing", "showcase.settings.ping", listOf(keys))
    for (button in 1..removeButtons) {
        val key = pingKeys(ctx).getOrNull(slotOf(ctx, button))
        element(ctx, "$removeButton$button")?.visible = key != null
        if (key != null) {
            ctx.scene.find("$removeButton$button")?.getComponent(ScriptUiButton::class)?.labelArgs = listOf(key.name)
        }
    }
    show(ctx, "SettingsPresses", "showcase.settings.presses", listOf("$presses"))
    show(ctx, "SettingsStatus", status, statusArgs)
}

fun open(ctx: ScriptContext) {
    say("hint")
    element(ctx, screen)?.visible = true
    if (inputContext < 0) inputContext = ctx.input.pushContext("showcase.settings")
    refresh(ctx)
}

fun close(ctx: ScriptContext) {
    ctx.controls.cancel()
    element(ctx, screen)?.visible = false
    element(ctx, "SettingsButton")?.focus()
}

fun changeFrameRate(ctx: ScriptContext, steps: Int) {
    val rates = ctx.game.frameRates
    val next = rates.indexOf(ctx.game.frameRate) + steps
    ctx.game.frameRate = rates[next.coerceIn(0, rates.size - 1)]
}

fun bind(ctx: ScriptContext, pressed: ScriptBinding) {
    val others = ctx.controls.conflicts(ping, pressed.code).map { ctx.controls.action(it)?.name ?: it }
    when {
        !ctx.controls.rebind(ping, pressed.code, "swap") -> say("refused", pressed.name)
        others.isEmpty() -> say("bound", pressed.name)
        else -> say("swapped", pressed.name, others.joinToString(", "))
    }
}

fun add(ctx: ScriptContext, pressed: ScriptBinding) {
    val others = ctx.controls.conflicts(ping, pressed.code).map { ctx.controls.action(it)?.name ?: it }
    when {
        pingKeys(ctx).any { it.code == pressed.code } -> say("already", pressed.name)
        !ctx.controls.add(ping, pressed.code, "share") -> say("refused", pressed.name)
        others.isEmpty() -> say("added", pressed.name)
        else -> say("shared", pressed.name, others.joinToString(", ", limit = 2))
    }
}

fun remove(ctx: ScriptContext, button: Int) {
    val slot = slotOf(ctx, button)
    val key = pingKeys(ctx).getOrNull(slot) ?: return
    if (!ctx.controls.remove(ping, slot)) return
    say("removed", key.name)
    // The first button of the line is the one that goes: the selection moves to a button that stays.
    if (slotOf(ctx, button) < 0) {
        element(ctx, if (button < removeButtons) "$removeButton${button + 1}" else "SettingsPingAdd")?.focus()
    }
}

fun waitForKey(ctx: ScriptContext, use: (ScriptBinding) -> Unit) {
    ctx.controls.listen("any", listenSeconds) { if (it != null) use(it) else say("cancelled") }
    say("listening")
}

fun click(ctx: ScriptContext, name: String?) {
    when (name) {
        "SettingsButton" -> open(ctx)
        "SettingsClose" -> close(ctx)
        "SettingsFrameRateDown" -> changeFrameRate(ctx, -1)
        "SettingsFrameRateUp" -> changeFrameRate(ctx, 1)
        "SettingsDisplaySwitch" -> ctx.game.fullscreen = !ctx.game.fullscreen
        "SettingsPingChange" -> waitForKey(ctx) { bind(ctx, it) }
        "SettingsPingAdd" -> if (pingKeys(ctx).size < removeButtons) waitForKey(ctx) { add(ctx, it) } else say("full")
        "SettingsPingReset" -> {
            ctx.controls.resetAll()
            say("reset")
        }
        else -> name?.substringAfter(removeButton, "")?.toIntOrNull()?.let { remove(ctx, it) }
    }
}

fun hover(name: String?) {
    when {
        name == "SettingsPingReset" -> say("reset.help")
        status == "showcase.settings.reset.help" -> say("hint")
    }
}

onCreate { ctx ->
    ctx.events.on("ui.clicked") { click(ctx, (it as? ScriptUiClick)?.entity?.name) }
    ctx.events.on("ui.value_changed") {
        val change = it as? ScriptUiSliderChange
        if (change != null) {
            volumes.find { "${it.name}Slider" == change.entity.name }?.level?.set(ctx.game, change.value)
        }
    }
    ctx.events.on("ui.hover_changed") { hover((it as? ScriptUiFocusChange)?.to?.name) }
}

onUpdate { ctx, _ ->
    val toggled = ctx.input.wasActionPressed("showcase.settings")
    val back = ctx.input.wasActionPressed("showcase.settings.back")
    if (ctx.input.wasActionPressed(ping)) presses++
    when {
        toggled && !isOpen(ctx) -> open(ctx)
        toggled || back -> close(ctx)
    }
    if (isOpen(ctx)) {
        refresh(ctx)
    } else if (inputContext >= 0 && !ctx.input.isActionDown("showcase.settings.back")) {
        // Kept until the key that closed the screen is let go, so that press does not open the pause menu.
        ctx.input.popContext(inputContext)
        inputContext = -1
    }
}
